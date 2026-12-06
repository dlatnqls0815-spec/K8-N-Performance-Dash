package com.grandeur5w.performance;

/**
 * Pure Kia K8 Gasoline/LPi (A8LF1 / A8MF1 8-speed AT) real-RPM gear estimator.
 * Uses real engine RPM directly (no virtual RPM override, no EV mode) and determines
 * the engaged forward gear 1..8 from CAN actual gear (when present) or speed/RPM ratio.
 */
public final class K8GasolineGearModel {
    /** Hyundai-Transys transverse 8-speed AT (A8LF1 / A8LF2 / A8MF1) gear ratios 1..8. */
    public static final double[] GEAR_RATIOS = {4.808, 2.901, 1.864, 1.424, 1.219, 1.000, 0.799, 0.648};
    /** Geometric mean of K8 3.5 FWD (3.510) and 2.5 / 3.5 AWD (3.648): within +-1.9% of both. */
    public static final double FINAL_DRIVE = 3.578;
    public static final double TIRE_CIRCUMFERENCE_M = 2.130; // 245/45R18 & 245/40R19
    private static final double MIN_MATCH_SPEED_KMH = 6.0;
    private static final double MIN_MATCH_RPM = 500.0;
    private static final double MAX_LOG_ERROR = 0.28;
    private static final double HOLD_LOG_ERROR = 0.095;
    private static final double SWITCH_MARGIN = 0.045;
    private static final long MIN_SHIFT_DWELL_NS = 180_000_000L;

    public static final class Result {
        public final Double displayRpm;
        public final int gear;
        public final boolean gearFromCan;

        Result(Double displayRpm, int gear, boolean gearFromCan) {
            this.displayRpm = displayRpm;
            this.gear = gear;
            this.gearFromCan = gearFromCan;
        }
    }

    private int estimatedGear = 0;
    private long lastShiftNs = -1L;

    public static double expectedTotalRatio(int gear) {
        if (gear < 1 || gear > GEAR_RATIOS.length) return Double.NaN;
        return GEAR_RATIOS[gear - 1] * FINAL_DRIVE;
    }

    public static double expectedRpmForSpeedAndGear(double speedKmh, int gear) {
        if (Double.isNaN(speedKmh) || Double.isInfinite(speedKmh) || speedKmh <= 0.0) return 0.0;
        if (gear < 1 || gear > GEAR_RATIOS.length) return 0.0;
        double wheelRpm = (speedKmh / 3.6) / TIRE_CIRCUMFERENCE_M * 60.0;
        return wheelRpm * expectedTotalRatio(gear);
    }

    public static int bestGearForRatio(double observedTotalRatio) {
        if (Double.isNaN(observedTotalRatio) || Double.isInfinite(observedTotalRatio) || observedTotalRatio <= 0.0) {
            return 0;
        }
        int best = 0;
        double bestErr = Double.POSITIVE_INFINITY;
        double logObs = Math.log(observedTotalRatio);
        for (int g = 1; g <= GEAR_RATIOS.length; g++) {
            double err = Math.abs(logObs - Math.log(expectedTotalRatio(g)));
            if (err < bestErr) {
                bestErr = err;
                best = g;
            }
        }
        return bestErr <= MAX_LOG_ERROR ? best : 0;
    }

    public synchronized void reset() {
        estimatedGear = 0;
        lastShiftNs = -1L;
    }

    /**
     * Update K8 8-speed engaged gear from real engine RPM and vehicle speed.
     *
     * @param speedKmh   Vehicle speed in km/h (nullable if stale)
     * @param realRpm    Measured ICE engine RPM (nullable if stale)
     * @param selector   Gear selector (0=P, 5=D, 6=N, 7=R, 12=M, -1=unknown)
     * @param actualGear CAN-reported forward gear 1..8 if available, else null
     * @param nowNs      Monotonic timestamp in nanoseconds
     */
    public synchronized Result update(Double speedKmh, Double realRpm, int selector, Integer actualGear, long nowNs) {
        boolean hasSpeed = speedKmh != null && !Double.isNaN(speedKmh) && !Double.isInfinite(speedKmh) && speedKmh >= 0.0;
        boolean hasRealRpm = realRpm != null && !Double.isNaN(realRpm) && !Double.isInfinite(realRpm) && realRpm >= 0.0;
        double speed = hasSpeed ? speedKmh.doubleValue() : 0.0;
        Double displayRpm = hasRealRpm ? realRpm : null;

        boolean forward = selector == 5 || selector == 12 || (selector < 0 && hasSpeed && speed >= 0.5);
        if (!forward) {
            estimatedGear = 0;
            lastShiftNs = -1L;
            return new Result(displayRpm, 0, false);
        }

        if (actualGear != null && actualGear.intValue() >= 1 && actualGear.intValue() <= 8) {
            int g = actualGear.intValue();
            if (estimatedGear != g) {
                estimatedGear = g;
                lastShiftNs = nowNs;
            }
            return new Result(displayRpm, g, true);
        }

        if (!hasSpeed) {
            return new Result(displayRpm, estimatedGear, false);
        }

        if (speed < MIN_MATCH_SPEED_KMH) {
            if (estimatedGear != 1) {
                estimatedGear = 1;
                lastShiftNs = nowNs;
            }
            return new Result(displayRpm, 1, false);
        }

        if (!hasRealRpm || realRpm.doubleValue() < MIN_MATCH_RPM) {
            int fallback = estimatedGear >= 1 && estimatedGear <= 8 ? estimatedGear : 1;
            return new Result(displayRpm, fallback, false);
        }

        double wheelRpm = (speed / 3.6) / TIRE_CIRCUMFERENCE_M * 60.0;
        if (wheelRpm <= 1.0) {
            estimatedGear = 1;
            return new Result(displayRpm, 1, false);
        }

        double observedRatio = realRpm.doubleValue() / wheelRpm;
        // High torque converter slip at low launch speed yields ratio > 1st gear -> stays in 1st.
        if (speed < 25.0 && observedRatio > expectedTotalRatio(1)) {
            if (estimatedGear != 1) {
                estimatedGear = 1;
                lastShiftNs = nowNs;
            }
            return new Result(displayRpm, 1, false);
        }

        double logObs = Math.log(observedRatio);
        int candidate = 0;
        double candidateErr = Double.POSITIVE_INFINITY;
        for (int g = 1; g <= GEAR_RATIOS.length; g++) {
            double err = Math.abs(logObs - Math.log(expectedTotalRatio(g)));
            if (err < candidateErr) {
                candidateErr = err;
                candidate = g;
            }
        }

        if (candidate == 0 || candidateErr > MAX_LOG_ERROR) {
            int held = estimatedGear >= 1 && estimatedGear <= 8 ? estimatedGear : 0;
            return new Result(displayRpm, held, false);
        }

        if (estimatedGear < 1 || estimatedGear > 8) {
            estimatedGear = candidate;
            lastShiftNs = nowNs;
            return new Result(displayRpm, estimatedGear, false);
        }

        if (candidate != estimatedGear) {
            double currentErr = Math.abs(logObs - Math.log(expectedTotalRatio(estimatedGear)));
            boolean dwelled = lastShiftNs < 0L || nowNs < lastShiftNs || (nowNs - lastShiftNs) >= MIN_SHIFT_DWELL_NS;
            boolean clearlyBetter = candidateErr + SWITCH_MARGIN < currentErr;
            if ((currentErr > HOLD_LOG_ERROR && clearlyBetter) || (dwelled && clearlyBetter)) {
                estimatedGear = candidate;
                lastShiftNs = nowNs;
            }
        }
        return new Result(displayRpm, estimatedGear, false);
    }
}
