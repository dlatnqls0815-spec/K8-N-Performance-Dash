package com.grandeur5w.performance;

/**
 * Pure Kia K8 1.6T Hybrid (A6MF2H-2 6-speed AT) virtual RPM & gear model.
 * No Android/IO dependencies. Shared logic with K8 N Active Sound Studio.
 */
public final class K8VirtualRpmModel {
    public static final double[] GEAR_RATIOS = {4.639, 2.826, 1.841, 1.386, 1.000, 0.772};
    public static final double FINAL_DRIVE = 3.648;
    public static final double REVERSE_RATIO = 3.385;
    public static final double TIRE_CIRCUMFERENCE_M = 2.130; // 245/45R18 & 245/40R19 (~0.678 m)
    public static final double IDLE_RPM = 780.0;
    public static final double MAX_RPM = 6500.0;
    private static final long MIN_UPSHIFT_DWELL_NS = 320_000_000L;
    private static final long MIN_DOWNSHIFT_DWELL_NS = 280_000_000L;

    public static final class Result {
        public final Double virtualRpm;
        public final Double displayRpm;
        public final int gear;
        public final boolean gearFromCan;
        public final boolean evActive;
        public final boolean displayVirtual;

        Result(Double virtualRpm, Double displayRpm, int gear, boolean gearFromCan,
               boolean evActive, boolean displayVirtual) {
            this.virtualRpm = virtualRpm;
            this.displayRpm = displayRpm;
            this.gear = gear;
            this.gearFromCan = gearFromCan;
            this.evActive = evActive;
            this.displayVirtual = displayVirtual;
        }
    }

    private int estimatedGear = 0;
    private long lastShiftNs = -1L;
    private double smoothedVirtualRpm = Double.NaN;
    private long lastUpdateNs = -1L;

    public static double rpmForSpeedAndGear(double speedKmh, int gear) {
        if (Double.isNaN(speedKmh) || Double.isInfinite(speedKmh) || speedKmh <= 0.0) return IDLE_RPM;
        if (gear < 1 || gear > GEAR_RATIOS.length) return IDLE_RPM;
        double wheelRpm = (speedKmh / 3.6) / TIRE_CIRCUMFERENCE_M * 60.0;
        return wheelRpm * GEAR_RATIOS[gear - 1] * FINAL_DRIVE;
    }

    public static double rpmForReverse(double speedKmh) {
        if (Double.isNaN(speedKmh) || Double.isInfinite(speedKmh) || speedKmh <= 0.0) return IDLE_RPM;
        double wheelRpm = (speedKmh / 3.6) / TIRE_CIRCUMFERENCE_M * 60.0;
        return Math.min(3200.0, Math.max(IDLE_RPM, wheelRpm * REVERSE_RATIO * FINAL_DRIVE));
    }

    public synchronized void reset() {
        estimatedGear = 0;
        lastShiftNs = -1L;
        smoothedVirtualRpm = Double.NaN;
        lastUpdateNs = -1L;
    }

    /**
     * Update virtual 6-speed gear, virtual RPM, EV indicator, and dashboard displayed RPM.
     *
     * @param speedKmh   Vehicle speed in km/h (nullable if stale)
     * @param realRpm    Measured ICE engine RPM (0 in EV mode; nullable if stale)
     * @param pedalPct   Accelerator pedal 0..100% (nullable)
     * @param selector   Gear selector (0=P, 5=D, 6=N, 7=R, 12=M, -1=unknown)
     * @param actualGear CAN-reported forward gear 1..6 if available, else null
     * @param sportMode  True in stock SPORT or MY DRIVE with Engine=SPORT
     * @param nowNs      Monotonic timestamp in nanoseconds
     */
    public synchronized Result update(Double speedKmh, Double realRpm, Double pedalPct,
                                      int selector, Integer actualGear, boolean sportMode, long nowNs) {
        boolean hasSpeed = speedKmh != null && !Double.isNaN(speedKmh) && !Double.isInfinite(speedKmh) && speedKmh >= 0.0;
        boolean hasRealRpm = realRpm != null && !Double.isNaN(realRpm) && !Double.isInfinite(realRpm) && realRpm >= 0.0;
        double speed = hasSpeed ? speedKmh.doubleValue() : 0.0;
        double pedal = (pedalPct != null && !Double.isNaN(pedalPct) && !Double.isInfinite(pedalPct))
                ? clamp(pedalPct.doubleValue(), 0.0, 100.0) : 0.0;
        double t = pedal / 100.0;

        boolean forward = selector == 5 || selector == 12 || (selector < 0 && hasSpeed && speed >= 0.5);
        boolean reverse = selector == 7;
        boolean parkOrNeutral = selector == 0 || selector == 6;

        int gear = 0;
        boolean gearFromCan = false;
        double targetRpm = Double.NaN;

        if (forward && hasSpeed) {
            if (actualGear != null && actualGear.intValue() >= 1 && actualGear.intValue() <= 6) {
                gear = actualGear.intValue();
                gearFromCan = true;
                if (estimatedGear != gear) {
                    estimatedGear = gear;
                    lastShiftNs = nowNs;
                }
            } else {
                gear = selectGear(speed, t, sportMode, nowNs);
                gearFromCan = false;
            }
            double locked = rpmForSpeedAndGear(speed, gear);
            if (gear == 1 && speed < 20.0) {
                double slipFloor = IDLE_RPM + t * 1450.0;
                double blend = clamp(speed / 20.0, 0.0, 1.0);
                targetRpm = Math.max(locked, slipFloor * (1.0 - blend) + locked * blend);
            } else {
                targetRpm = Math.max(IDLE_RPM, locked);
            }
            targetRpm = clamp(targetRpm, IDLE_RPM, MAX_RPM);
        } else if (forward && actualGear != null && actualGear.intValue() >= 1 && actualGear.intValue() <= 6) {
            gear = actualGear.intValue();
            gearFromCan = true;
        } else if (reverse && hasSpeed) {
            estimatedGear = 0;
            double revRpm = rpmForReverse(speed);
            if (speed < 10.0) {
                double slipFloor = IDLE_RPM + t * 900.0;
                double blend = clamp(speed / 10.0, 0.0, 1.0);
                targetRpm = Math.max(revRpm, slipFloor * (1.0 - blend) + revRpm * blend);
            } else {
                targetRpm = revRpm;
            }
            targetRpm = clamp(targetRpm, IDLE_RPM, 3200.0);
        } else if (parkOrNeutral && (hasSpeed || hasRealRpm)) {
            estimatedGear = 0;
            if (hasRealRpm && realRpm.doubleValue() >= 450.0) {
                targetRpm = clamp(realRpm.doubleValue(), IDLE_RPM, MAX_RPM);
            } else {
                targetRpm = clamp(IDLE_RPM + t * 2800.0, IDLE_RPM, 4500.0);
            }
        } else {
            estimatedGear = 0;
            smoothedVirtualRpm = Double.NaN;
            lastUpdateNs = -1L;
        }

        Double virtualOut = null;
        if (!Double.isNaN(targetRpm)) {
            if (Double.isNaN(smoothedVirtualRpm) || lastUpdateNs < 0L || nowNs < lastUpdateNs) {
                smoothedVirtualRpm = targetRpm;
            } else {
                double dtSec = clamp((nowNs - lastUpdateNs) / 1_000_000_000.0, 0.005, 0.25);
                double tau = targetRpm >= smoothedVirtualRpm ? 0.055 : 0.115;
                double alpha = 1.0 - Math.exp(-dtSec / tau);
                smoothedVirtualRpm = clamp(smoothedVirtualRpm + (targetRpm - smoothedVirtualRpm) * alpha, IDLE_RPM, MAX_RPM);
            }
            lastUpdateNs = nowNs;
            virtualOut = Double.valueOf(smoothedVirtualRpm);
        }

        boolean engineOff = hasRealRpm && realRpm.doubleValue() <= 50.0;
        boolean drivingOrEngaged = (hasSpeed && speed >= 0.5) || selector == 5 || selector == 7 || selector == 12;
        boolean evActive = engineOff && drivingOrEngaged;

        boolean useVirtualDisplay = sportMode && virtualOut != null;
        Double displayRpm = useVirtualDisplay ? virtualOut : (hasRealRpm ? realRpm : null);
        return new Result(virtualOut, displayRpm, gear, gearFromCan, evActive, useVirtualDisplay);
    }

    private int selectGear(double speedKmh, double throttle, boolean sportMode, long nowNs) {
        if (speedKmh < 3.0) {
            if (estimatedGear != 1) {
                estimatedGear = 1;
                lastShiftNs = nowNs;
            }
            return 1;
        }
        if (estimatedGear < 1 || estimatedGear > 6) {
            estimatedGear = initialGearForSpeed(speedKmh, sportMode);
            lastShiftNs = nowNs;
            return estimatedGear;
        }

        double upshiftRpm = sportMode ? (3150.0 + throttle * 3050.0) : (2350.0 + throttle * 3550.0);
        double downshiftRpm = sportMode ? (1650.0 + throttle * 2250.0) : (1250.0 + throttle * 1950.0);
        long dwellNs = (lastShiftNs >= 0L && nowNs >= lastShiftNs) ? (nowNs - lastShiftNs) : Long.MAX_VALUE;

        double curRpm = rpmForSpeedAndGear(speedKmh, estimatedGear);
        if (estimatedGear < 6 && curRpm >= upshiftRpm
                && (dwellNs >= MIN_UPSHIFT_DWELL_NS || curRpm >= 6250.0)) {
            int next = estimatedGear;
            while (next < 6 && rpmForSpeedAndGear(speedKmh, next) >= upshiftRpm) {
                next++;
                if (curRpm < 6250.0) break;
            }
            estimatedGear = next;
            lastShiftNs = nowNs;
        } else if (estimatedGear > 1 && curRpm <= downshiftRpm
                && (dwellNs >= MIN_DOWNSHIFT_DWELL_NS || throttle >= 0.75)) {
            int next = estimatedGear;
            while (next > 1 && rpmForSpeedAndGear(speedKmh, next) <= downshiftRpm
                    && rpmForSpeedAndGear(speedKmh, next - 1) <= 6100.0) {
                next--;
                if (throttle < 0.75) break;
            }
            if (next != estimatedGear) {
                estimatedGear = next;
                lastShiftNs = nowNs;
            }
        }
        return estimatedGear;
    }

    private static int initialGearForSpeed(double speedKmh, boolean sportMode) {
        double targetMinRpm = sportMode ? 2300.0 : 1750.0;
        for (int g = 6; g >= 1; g--) {
            if (rpmForSpeedAndGear(speedKmh, g) >= targetMinRpm) {
                return g;
            }
        }
        return 1;
    }

    private static double clamp(double value, double lo, double hi) {
        return value < lo ? lo : (value > hi ? hi : value);
    }
}
