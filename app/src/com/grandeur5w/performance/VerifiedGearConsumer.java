package com.grandeur5w.performance;

/** K8 GL3HEV Gen3 CAN-FD hscan_mux record router. */
public final class VerifiedGearConsumer implements HscanFrameDecoder.Sink {
    public static final int FN_CLU_01_1 = 0x0044;  // speed (10-bit * 0.5 km/h)
    public static final int FN_EMS_07_2 = 0x0063;  // real engine RPM (16-bit * 0.25) + 10-bit pedal
    public static final int FN_EMS_08_1 = 0x0066;  // coolant temp
    public static final int FN_ESC_01_3 = 0x007d;  // brake pressure bar
    public static final int FN_HTCU_04_1 = 0x00c4; // gear selector
    public static final int FN_SAS_01_1 = 0x00f7;  // steering angle
    public static final int FN_YRS_01_2 = 0x0102;  // IMU lateral & longitudinal G

    private final LiveModel model;
    public long matchingFrames, selectorRecords, currentRecords, thermalRecords, thermalBoundaryRecords;
    public long voltageRecords, intakeRecords, pressureRecords, pedalRecords, steeringRecords, esp12Records;
    public long canSpeedRecords, canRpmRecords;

    public VerifiedGearConsumer(LiveModel value) { model = value; }

    public static double decodeCanSpeedKmh(byte[] p) {
        if (p == null || p.length != 8) return Double.NaN;
        int raw = ((p[7] & 0x03) << 8) | (p[6] & 255);
        return raw == 0x3ff ? Double.NaN : raw * 0.5d;
    }

    public static double decodeRealEngineRpm(byte[] p) {
        if (p == null || p.length != 8) return Double.NaN;
        int raw = ((p[3] & 0x0f) << 12) | ((p[2] & 255) << 4) | ((p[1] & 255) >>> 4);
        if (raw == 0xffff) return Double.NaN;
        double rpm = raw * 0.25d;
        return rpm >= 0.0 && rpm <= 8000.0 ? rpm : Double.NaN;
    }

    public static int decodeGearSelector(byte[] p) {
        if (p == null || p.length != 8) return -1;
        return (p[5] >>> 4) & 0x0f;
    }

    public void onFrame(HscanFrameDecoder.Frame f) {
        if (f.sender != 0x0b || f.receiver != 0x8e || f.type != 1 || f.function != 0x8bc7
                || !f.canFdHypothesis || !f.completeBatch) return;
        long at = f.completedArrivalNs;
        model.stream(at);
        matchingFrames++;
        for (HscanFrameDecoder.Record r : f.records) {
            if (r.length != 8) continue;
            switch (r.micomFunction) {
                case FN_CLU_01_1: {
                    byte[] p = r.payloadBytes();
                    double kph = decodeCanSpeedKmh(p);
                    if (!Double.isNaN(kph)) {
                        model.canSpeed(Double.valueOf(kph), at);
                        canSpeedRecords++;
                    }
                    break;
                }
                case FN_EMS_07_2: {
                    byte[] p = r.payloadBytes();
                    double realRpm = decodeRealEngineRpm(p);
                    if (!Double.isNaN(realRpm)) {
                        model.canRpm(Double.valueOf(realRpm), at);
                        canRpmRecords++;
                    }
                    PedalThrottleCandidate pedal = PedalThrottleCandidate.decode(r.micomFunction, p);
                    if (pedal != null) {
                        model.pedal(pedal, at);
                        pedalRecords++;
                    }
                    break;
                }
                case FN_EMS_08_1: {
                    TemperatureCandidate temp = TemperatureCandidate.decode(r.micomFunction, r.payloadBytes());
                    if (temp != null) {
                        model.thermal(temp, at);
                        thermalRecords++;
                        if (temp.boundaryValue) thermalBoundaryRecords++;
                    }
                    break;
                }
                case FN_ESC_01_3: {
                    Esp12Candidate brake = Esp12Candidate.decodeBrake(r.micomFunction, r.payloadBytes());
                    if (brake != null) {
                        model.chassisBrake(brake, at);
                        esp12Records++;
                    }
                    break;
                }
                case FN_HTCU_04_1: {
                    int sel = decodeGearSelector(r.payloadBytes());
                    if (sel >= 0) {
                        model.selector(sel, at);
                        selectorRecords++;
                    }
                    break;
                }
                case FN_SAS_01_1: {
                    SteeringCandidate steering = SteeringCandidate.decode(r.micomFunction, r.payloadBytes());
                    if (steering != null) {
                        model.steering(steering, at);
                        steeringRecords++;
                    }
                    break;
                }
                case FN_YRS_01_2: {
                    Esp12Candidate imu = Esp12Candidate.decodeImu(r.micomFunction, r.payloadBytes());
                    if (imu != null) {
                        model.chassisImu(imu, at);
                        esp12Records++;
                    }
                    break;
                }
                default:
                    break;
            }
        }
    }
}
