package com.grandeur5w.performance;

/** Values, source identity, freshness, and K8 6AT HEV / 8AT Gasoline logic. No Android/OEM/IO. */
public final class LiveModel {
    public static final long DYNAMIC_TTL_NS = 1500000000L;
    public static final String LABEL_HEV = "K8 · 1.6T HYBRID";
    public static final String LABEL_ICE = "K8 · GASOLINE 8AT";
    private final K8VirtualRpmModel virtualModel = new K8VirtualRpmModel();
    private final K8GasolineGearModel gasolineGearModel = new K8GasolineGearModel();
    private boolean iceMode;

    private Double speed, canSpeed, rpm, canRpm, outside;
    private Double voltage, pedal, steering;
    private Esp12Candidate chassisImu, chassisBrake;
    private long chassisImuAt = -1, chassisBrakeAt = -1;

    public static final class ChassisSnapshot {
        public final Double longitudinalG, lateralG, brakeBar, longitudinalMps2, lateralMps2;
        public final int longitudinalRaw, lateralRaw, pressureRaw, longitudinalFlags, lateralFlags, pressureFlags;
        public final long ageMs;
        public final String status;

        ChassisSnapshot(Esp12Candidate imu, boolean imuLive, Esp12Candidate brake, boolean brakeLive, long age) {
            ageMs = age;
            longitudinalRaw = imu == null ? -1 : imu.longitudinalRaw;
            lateralRaw = imu == null ? -1 : imu.lateralRaw;
            pressureRaw = brake == null ? -1 : brake.pressureRaw;
            longitudinalFlags = imu == null ? -1 : imu.longitudinalFlags();
            lateralFlags = imu == null ? -1 : imu.lateralFlags();
            pressureFlags = brake == null ? -1 : brake.pressureFlags();
            boolean lon = imuLive && imu != null && imu.hasImu && !imu.longitudinalBoundary && longitudinalFlags == 0;
            boolean lat = imuLive && imu != null && imu.hasImu && !imu.lateralBoundary && lateralFlags == 0;
            boolean pressure = brakeLive && brake != null && brake.hasPressure && !brake.pressureBoundary && pressureFlags == 0;
            longitudinalG = lon ? imu.longitudinalG : null;
            lateralG = lat ? imu.lateralG : null;
            brakeBar = pressure ? brake.pressureBar : null;
            longitudinalMps2 = lon ? imu.longitudinalMps2 : null;
            lateralMps2 = lat ? imu.lateralMps2 : null;
            status = (!imuLive && !brakeLive) ? "IMU·ESC 수신 대기"
                    : (lon && lat && pressure) ? "K8 CAN-FD 참고 수신 중" : "IMU·ESC 상태 확인 중";
        }
    }

    private int pedalRaw = -1, steeringRaw = -1, steeringSignedRaw = 0, steeringStatusRaw = -1;
    private long pedalAt = -1, steeringAt = -1;
    private int voltageRaw = -1, voltageState = -1, voltageInvalid = -1, voltageError = -1, intakeRaw = -1, tireUnit = -1, pressureStatus = -1;
    private long voltageAt = -1, intakeAt = -1, pressureAt = -1, tireUnitAt = -1;
    private final int[] pressureRaw = {-1, -1, -1, -1};
    private final Double[] thermal = new Double[3];
    private final int[] thermalRaw = {-1, -1, -1};
    private final long[] thermalAt = {-1, -1, -1};
    private long speedAt = -1, canSpeedAt = -1, rpmAt = -1, canRpmAt = -1;
    private long temperatureAt = -1, readyAt = -1, selectorAt = -1, binderSelectorAt = -1, currentAt = -1, streamAt = -1, manualSince = -1;
    private int selector = -1, binderSelector = -1, current = -1;
    private boolean stream, temperatureTrusted, stopped;
    private String phase = "K8 연결 확인 중";

    public static final class Snapshot {
        public final Double speed, rpm, realRpm, virtualRpm, outside, transmission, coolant, engineOil;
        public final boolean evActive, rpmVirtual, iceMode;
        public final String vehicleLabel;
        public final int calculatedGear;
        public final int[] thermalRaw;
        public final long[] thermalAgeMs;
        public final String gear, gearMode, status;
        public final boolean complete, streamLive;
        public final long temperatureAgeMs;
        public final Double voltage;
        public final Double[] pressures;
        public final int voltageRaw, voltageState, voltageInvalid, voltageError, intakeRaw, tireUnit, pressureStatus;
        public final int[] pressureRaw;
        public final long voltageAgeMs, pressureAgeMs, intakeAgeMs;
        public final String auxiliaryStatus;
        public final Double pedal, steering;
        public final int pedalRaw, steeringRaw, steeringSignedRaw, steeringStatusRaw;
        public final long pedalAgeMs, steeringAgeMs;
        public final String drivingStatus;
        public final ChassisSnapshot chassis;
        public final long capturedNs;
        public final long[] remainingMs;

        Snapshot(Double s, Double displayRpm, Double realRpmVal, Double virtualRpmVal,
                 boolean ev, boolean isVirt, boolean isIce, String vehicleLbl, int calcGear,
                 Double t, String g, String m, String text, boolean all, boolean wire, long tempAge,
                 Double[] values, int[] raw, long[] ages, Double volts, Double[] psi, int[] slots,
                 int vr, int vs, int vi, int ve, int ir, int unit, int ps, long va, long pa, long ia, String aux,
                 Double ped, Double steer, int pr, int sr, int ss, int statusRaw, long pat, long sat, String driving,
                 ChassisSnapshot chassisValue, long observedAt, long[] leases) {
            speed = s;
            rpm = displayRpm;
            realRpm = realRpmVal;
            virtualRpm = virtualRpmVal;
            evActive = ev;
            rpmVirtual = isVirt;
            iceMode = isIce;
            vehicleLabel = vehicleLbl;
            calculatedGear = calcGear;
            outside = t;
            gear = g;
            gearMode = m;
            status = text;
            complete = all;
            streamLive = wire;
            temperatureAgeMs = tempAge;
            transmission = values[0];
            coolant = values[1];
            engineOil = values[2];
            thermalRaw = raw.clone();
            thermalAgeMs = ages.clone();
            voltage = volts;
            pressures = psi.clone();
            pressureRaw = slots.clone();
            voltageRaw = vr;
            voltageState = vs;
            voltageInvalid = vi;
            voltageError = ve;
            intakeRaw = ir;
            tireUnit = unit;
            pressureStatus = ps;
            voltageAgeMs = va;
            pressureAgeMs = pa;
            intakeAgeMs = ia;
            auxiliaryStatus = aux;
            pedal = ped;
            steering = steer;
            pedalRaw = pr;
            steeringRaw = sr;
            steeringSignedRaw = ss;
            steeringStatusRaw = statusRaw;
            pedalAgeMs = pat;
            steeringAgeMs = sat;
            drivingStatus = driving;
            chassis = chassisValue;
            capturedNs = observedAt;
            remainingMs = leases.clone();
        }
    }

    private static boolean finite(double x) { return !Double.isNaN(x) && !Double.isInfinite(x); }
    private static boolean fresh(long at, long now) { return at >= 0 && now >= at && now - at < DYNAMIC_TTL_NS; }
    private static long remaining(long at, long now) { return fresh(at, now) ? (DYNAMIC_TTL_NS - (now - at)) / 1000000L : 0; }
    private static long age(long at, long now) { return at >= 0 && now >= at ? (now - at) / 1000000L : -1; }

    public synchronized void phase(String text) { phase = text; }

    public synchronized void setIceMode(boolean value) {
        if (iceMode != value) {
            iceMode = value;
            virtualModel.reset();
            gasolineGearModel.reset();
        }
    }

    public synchronized boolean isIceMode() { return iceMode; }

    public synchronized void speed(Double value, long at) {
        speed = value != null && finite(value) && value >= 0 && value <= 300 ? value : null;
        speedAt = at;
    }

    public synchronized void canSpeed(Double value, long at) {
        if (stopped) return;
        canSpeed = value != null && finite(value) && value >= 0 && value <= 300 ? value : null;
        canSpeedAt = at;
    }

    public synchronized void rpm(Double value, long at) {
        rpm = value != null && finite(value) && value >= 0 && value <= 8000 ? value : null;
        rpmAt = at;
    }

    public synchronized void canRpm(Double value, long at) {
        if (stopped) return;
        canRpm = value != null && finite(value) && value >= 0 && value <= 8000 ? value : null;
        canRpmAt = at;
    }

    public synchronized void stream(long at) {
        if (stopped) return;
        stream = true;
        streamAt = at;
    }

    public synchronized void streamClosed() {
        chassisImu = null; chassisBrake = null;
        chassisImuAt = -1; chassisBrakeAt = -1;
        canSpeed = null; canSpeedAt = -1;
        canRpm = null; canRpmAt = -1;
        for (int i = 0; i < 3; i++) { thermal[i] = null; thermalRaw[i] = -1; thermalAt[i] = -1; }
        pedal = steering = null;
        pedalRaw = steeringRaw = steeringStatusRaw = -1;
        steeringSignedRaw = 0;
        pedalAt = steeringAt = -1;
        voltage = null;
        voltageRaw = voltageState = voltageInvalid = voltageError = intakeRaw = -1;
        voltageAt = intakeAt = pressureAt = -1;
        pressureStatus = -1;
        for (int i = 0; i < 4; i++) pressureRaw[i] = -1;
        stream = false;
        selector = -1; current = -1;
        selectorAt = -1; currentAt = -1; manualSince = -1;
        virtualModel.reset();
        gasolineGearModel.reset();
    }

    public synchronized void selector(int value, long at) {
        if (stopped) return;
        if (value == 12 && selector != 12) manualSince = at;
        if (value != 12) manualSince = -1;
        selector = value;
        selectorAt = at;
    }

    public synchronized void binderSelector(int value, long at) {
        if (stopped) return;
        binderSelector = value;
        binderSelectorAt = at;
    }

    public synchronized void current(int value, long at) {
        if (stopped) return;
        current = value;
        currentAt = at;
    }

    public synchronized void temperatureReady(boolean trusted, long at) {
        temperatureTrusted = trusted;
        readyAt = at;
    }

    public synchronized void temperature(float c, int state, long at) {
        boolean valid = finite(c) && c > -40 && c <= 60 && state != 0 && state != 1 && state != 254 && state != 255;
        outside = valid ? Double.valueOf(c) : null;
        temperatureAt = at;
    }

    public synchronized void thermal(TemperatureCandidate c, long at) {
        if (stopped || c == null) return;
        int i = c.functionCode == TemperatureCandidate.TRANSMISSION_FUNCTION ? 0
                : (c.functionCode == TemperatureCandidate.COOLANT_FUNCTION
                || c.functionCode == TemperatureCandidate.ICE_COOLANT_FUNCTION) ? 1 : 2;
        thermalRaw[i] = c.rawValue;
        thermalAt[i] = at;
        thermal[i] = c.boundaryValue ? null : Double.valueOf(c.convertedC);
    }

    public synchronized void auxiliary(IntakeVoltageCandidate c, long at) {
        if (stopped || c == null) return;
        if (c.functionCode == IntakeVoltageCandidate.INTAKE_FUNCTION) { intakeRaw = c.rawValue; intakeAt = at; return; }
        voltageAt = at;
        voltageRaw = c.rawValue;
        voltageState = c.stateBit;
        voltageInvalid = c.invalidBit;
        voltageError = c.errorBit;
        voltage = !c.boundaryValue && c.invalidBit == 0 && c.errorBit == 0 ? c.candidate : null;
    }

    public synchronized void pressure(PressureCandidate c, long at) {
        if (stopped || c == null) return;
        System.arraycopy(c.slots, 0, pressureRaw, 0, 4);
        pressureStatus = c.header1;
        pressureAt = at;
    }

    /** K8 TPMS_01 candidate: only a plausible set of four pressures is shown (see TpmsCandidate). */
    public synchronized void pressureCandidate(TpmsCandidate c, long at) {
        if (stopped || c == null) return;
        System.arraycopy(c.slots, 0, pressureRaw, 0, 4);
        pressureStatus = c.plausible ? 1 : 0;
        pressureAt = at;
    }

    public synchronized void chassisImu(Esp12Candidate c, long at) {
        if (stopped || c == null) return;
        chassisImu = c;
        chassisImuAt = at;
    }

    public synchronized void chassisBrake(Esp12Candidate c, long at) {
        if (stopped || c == null) return;
        chassisBrake = c;
        chassisBrakeAt = at;
    }

    public synchronized void chassis(Esp12Candidate c, long at) {
        if (stopped || c == null) return;
        if (c.hasImu) { chassisImu = c; chassisImuAt = at; }
        if (c.hasPressure) { chassisBrake = c; chassisBrakeAt = at; }
    }

    public synchronized void tireUnit(int raw, long at) {
        if (stopped) return;
        if (raw != 0 || tireUnit != 0) {
            pressureAt = -1;
            for (int i = 0; i < 4; i++) pressureRaw[i] = -1;
        }
        tireUnit = raw;
        tireUnitAt = at;
    }

    public synchronized void pedal(PedalThrottleCandidate c, long at) {
        if (stopped || c == null) return;
        pedalRaw = c.rawValue;
        pedalAt = at;
        pedal = c.boundaryValue ? null : c.candidate;
    }

    public synchronized void steering(SteeringCandidate c, long at) {
        if (stopped || c == null) return;
        steeringRaw = c.rawValue;
        steeringSignedRaw = c.signedRaw;
        steeringStatusRaw = c.statusRaw;
        steeringAt = at;
        steering = c.boundaryValue ? null : c.candidate;
    }

    public synchronized void stop() {
        stopped = true;
        speed = null; canSpeed = null; rpm = null; canRpm = null; outside = null;
        binderSelector = -1; binderSelectorAt = -1;
        streamClosed();
        phase = "연결 종료";
    }

    public synchronized Snapshot snapshot(long now) {
        return snapshot(now, false);
    }

    public synchronized Snapshot snapshot(long now, boolean engineSport) {
        boolean wire = !stopped && stream && fresh(streamAt, now);

        // Prefer high-rate CAN-FD speed/RPM when fresh; seamlessly fall back to Binder cache.
        boolean useCanSpeed = wire && fresh(canSpeedAt, now) && canSpeed != null;
        Double s = useCanSpeed ? canSpeed : (!stopped && fresh(speedAt, now) ? speed : null);
        long effectiveSpeedAt = useCanSpeed ? canSpeedAt : speedAt;

        boolean useCanRpm = wire && fresh(canRpmAt, now) && canRpm != null;
        Double realRpmVal = useCanRpm ? canRpm : (!stopped && fresh(rpmAt, now) ? rpm : null);
        long effectiveRpmAt = useCanRpm ? canRpmAt : rpmAt;

        Double t = !stopped && temperatureTrusted && fresh(readyAt, now) && temperatureAt >= 0 && now >= temperatureAt ? outside : null;
        Double ped = wire && fresh(pedalAt, now) ? pedal : null;
        Double steer = wire && fresh(steeringAt, now) ? steering : null;

        boolean canSelFresh = wire && fresh(selectorAt, now);
        boolean binderSelFresh = !stopped && fresh(binderSelectorAt, now);
        int effectiveSelector = canSelFresh ? selector : (binderSelFresh ? binderSelector : -1);
        long effectiveSelectorAt = canSelFresh ? selectorAt : binderSelectorAt;

        int maxGear = iceMode ? 8 : 6;
        Integer actualGear = (wire && current >= 1 && current <= maxGear && fresh(currentAt, now)
                && (effectiveSelector != 12 || currentAt >= manualSince)) ? Integer.valueOf(current) : null;

        Double displayRpm;
        Double virtualRpmVal;
        boolean evActive;
        boolean displayVirtual;
        int calcGear;
        if (iceMode) {
            K8GasolineGearModel.Result gr = gasolineGearModel.update(s, realRpmVal, effectiveSelector, actualGear, now);
            displayRpm = gr.displayRpm;
            virtualRpmVal = null;
            evActive = false;
            displayVirtual = false;
            calcGear = gr.gear;
        } else {
            K8VirtualRpmModel.Result vr = virtualModel.update(s, realRpmVal, ped, effectiveSelector, actualGear, engineSport, now);
            displayRpm = vr.displayRpm;
            virtualRpmVal = vr.virtualRpm;
            evActive = vr.evActive;
            displayVirtual = vr.displayVirtual;
            calcGear = vr.gear;
        }

        String g = null, mode = "기어 확인 중";
        if (effectiveSelector >= 0) {
            switch (effectiveSelector) {
                case 0: g = "P"; mode = "주차"; break;
                case 7: g = "R"; mode = "후진"; break;
                case 6: g = "N"; mode = "중립"; break;
                case 5:
                    g = calcGear >= 1 && calcGear <= maxGear ? "D" + calcGear : "D";
                    mode = "자동";
                    break;
                case 12:
                    mode = "수동";
                    if (calcGear >= 1 && calcGear <= maxGear) g = Integer.toString(calcGear);
                    break;
                default: break;
            }
        }

        Double[] values = new Double[3];
        long[] ages = new long[3];
        for (int i = 0; i < 3; i++) {
            values[i] = wire && fresh(thermalAt[i], now) ? thermal[i] : null;
            ages[i] = age(thermalAt[i], now);
        }

        boolean basic = s != null && displayRpm != null && g != null;
        boolean complete = basic && t != null && values[1] != null;
        String vehicleTag = iceMode ? "K8 가솔린 8AT" : "K8 HEV";
        String status = stopped ? "연결 종료"
                : complete ? (vehicleTag + " 실차 수신 중")
                : basic ? "온도 수신 확인 중"
                : (s != null || realRpmVal != null) ? (g == null ? "기어 수신 확인 중" : (vehicleTag + " 수신 중"))
                : phase;

        Double volts = wire && fresh(voltageAt, now) ? voltage : null;
        Double[] psi = new Double[4];
        boolean allPressure = true;
        boolean unitGood = !stopped && tireUnit == 0 && fresh(tireUnitAt, now);
        for (int i = 0; i < 4; i++) {
            psi[i] = wire && unitGood && pressureStatus == 1 && fresh(pressureAt, now) && pressureRaw[i] > 0 && pressureRaw[i] < 255
                    ? Double.valueOf(pressureRaw[i]) : null;
            allPressure &= psi[i] != null;
        }
        String aux = stopped ? "연결 종료" : (volts != null && allPressure) ? "전압·공기압 수신 중" : "전압·공기압 미지원/대기";
        String driving = stopped ? "연결 종료" : (ped != null && steer != null) ? "페달·조향각 수신 중" : "페달·조향각 수신 대기";

        boolean imuLive = wire && fresh(chassisImuAt, now);
        boolean brakeLive = wire && fresh(chassisBrakeAt, now);
        long chassisNewestAt = Math.max(imuLive ? chassisImuAt : -1, brakeLive ? chassisBrakeAt : -1);
        long chassisAge = chassisNewestAt >= 0 ? age(chassisNewestAt, now) : -1;
        ChassisSnapshot chassisSnap = new ChassisSnapshot(chassisImu, imuLive, chassisBrake, brakeLive, chassisAge);

        long wireLease = wire ? remaining(streamAt, now) : 0;
        long speedLease = s == null ? 0 : remaining(effectiveSpeedAt, now);
        long rpmLease = displayRpm == null ? 0 : (displayVirtual ? speedLease : remaining(effectiveRpmAt, now));
        long selectorLease = effectiveSelector < 0 ? 0 : (canSelFresh ? Math.min(wireLease, remaining(effectiveSelectorAt, now)) : remaining(effectiveSelectorAt, now));
        long gearLease = g == null ? 0 : (actualGear != null ? Math.min(selectorLease, remaining(currentAt, now)) : selectorLease);
        long chassisLease = chassisNewestAt < 0 ? 0 : Math.min(wireLease, remaining(chassisNewestAt, now));

        long[] leases = {
                speedLease, rpmLease, t == null ? 0 : remaining(readyAt, now), gearLease, selectorLease, wireLease,
                values[0] == null ? 0 : Math.min(wireLease, remaining(thermalAt[0], now)),
                values[1] == null ? 0 : Math.min(wireLease, remaining(thermalAt[1], now)),
                values[2] == null ? 0 : Math.min(wireLease, remaining(thermalAt[2], now)),
                volts == null ? 0 : Math.min(wireLease, remaining(voltageAt, now)),
                unitGood ? Math.min(wireLease, Math.min(remaining(pressureAt, now), remaining(tireUnitAt, now))) : 0,
                ped == null ? 0 : Math.min(wireLease, remaining(pedalAt, now)),
                steer == null ? 0 : Math.min(wireLease, remaining(steeringAt, now)),
                chassisLease
        };
        return new Snapshot(s, displayRpm, realRpmVal, virtualRpmVal, evActive, displayVirtual, iceMode,
                iceMode ? LABEL_ICE : LABEL_HEV, calcGear,
                t, g, mode, status, complete, wire, age(temperatureAt, now),
                values, thermalRaw, ages, volts, psi, pressureRaw,
                voltageRaw, voltageState, voltageInvalid, voltageError, intakeRaw, tireUnit, pressureStatus,
                age(voltageAt, now), age(pressureAt, now), age(intakeAt, now), aux,
                ped, steer, pedalRaw, steeringRaw, steeringSignedRaw, steeringStatusRaw,
                age(pedalAt, now), age(steeringAt, now), driving, chassisSnap, now, leases);
    }
}
