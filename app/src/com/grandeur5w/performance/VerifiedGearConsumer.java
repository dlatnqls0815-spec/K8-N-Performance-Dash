package com.grandeur5w.performance;

/**
 * K8 Gen3 CAN-FD hscan_mux record router.
 * Dispatches strictly against either the HEV table (CanGEN3HevMessage) or the ICE/Gasoline table
 * (CanGEN3GeneralMessage) so shared function codes like 0x0044 and 0x00c4 never collide.
 */
public final class VerifiedGearConsumer implements HscanFrameDecoder.Sink {
    // HEV Gen3 CAN-FD micomFunctionFD codes (CanGEN3HevMessage)
    public static final int FN_CLU_01_1 = 0x0044;  // speed (10-bit * 0.5 km/h)
    public static final int FN_EMS_07_2 = 0x0063;  // real engine RPM (16-bit * 0.25) + 10-bit pedal
    public static final int FN_EMS_08_1 = 0x0066;  // coolant temp
    public static final int FN_ESC_01_3 = 0x007d;  // brake pressure bar
    public static final int FN_HTCU_04_1 = 0x00c4; // gear selector
    public static final int FN_SAS_01_1 = 0x00f7;  // steering angle
    public static final int FN_YRS_01_2 = 0x0102;  // IMU lateral & longitudinal G

    // ICE / Gasoline Gen3 CAN-FD micomFunctionFD codes (CanGEN3GeneralMessage)
    public static final int ICE_FN_CLU_01_1 = 0x0029; // speed (10-bit * 0.5 km/h)
    public static final int ICE_FN_EMS_01_3 = 0x0049; // real engine RPM (16-bit * 0.25)
    public static final int ICE_FN_EMS_02_1 = 0x004b; // coolant temp (p[5] * 0.75 - 48)
    public static final int ICE_FN_EMS_02_2 = 0x004c; // 10-bit accelerator pedal
    public static final int ICE_FN_ESC_01_3 = 0x0070; // 12-bit brake pressure bar
    public static final int ICE_FN_SAS_01_1 = 0x00af; // steering angle
    public static final int ICE_FN_TCU_01_1 = 0x00b3; // gear selector (p[4] & 0x0f)
    public static final int ICE_FN_YRS_01_2 = 0x00c6; // IMU lateral & longitudinal G

    private final LiveModel model;
    public final boolean iceMode;
    public long matchingFrames, selectorRecords, currentRecords, thermalRecords, thermalBoundaryRecords;
    public long voltageRecords, intakeRecords, pressureRecords, pedalRecords, steeringRecords, esp12Records;
    public long canSpeedRecords, canRpmRecords;

    public VerifiedGearConsumer(LiveModel value) { this(value, false); }

    public VerifiedGearConsumer(LiveModel value, boolean iceMode) {
        this(value, iceMode, null);
    }

    /** catalog may be null (tests); when set, every forwarded record is kept for the saved log. */
    public VerifiedGearConsumer(LiveModel value, boolean iceMode, RawCanCatalog catalog) {
        this.model = value;
        this.iceMode = iceMode;
        this.catalog = catalog;
        if (catalog != null) catalog.configure(iceMode);
    }

    private final RawCanCatalog catalog;
    public long tpmsRecords;

    private void tpms(HscanFrameDecoder.Record r, long at) {
        TpmsCandidate c = TpmsCandidate.decode(r.micomFunction, iceMode, r.payloadBytes());
        if (c != null) { model.pressureCandidate(c, at); tpmsRecords++; }
    }

    public static double decodeCanSpeedKmh(byte[] p) {
        if (p == null || p.length != 8) return Double.NaN;
        int raw = ((p[7] & 0x03) << 8) | (p[6] & 255);
        return raw == 0x3ff ? Double.NaN : raw * 0.5d;
    }

    /** HEV EMS_07_10ms_2 real engine RPM decoder. */
    public static double decodeRealEngineRpm(byte[] p) {
        if (p == null || p.length != 8) return Double.NaN;
        int raw = ((p[3] & 0x0f) << 12) | ((p[2] & 255) << 4) | ((p[1] & 255) >>> 4);
        if (raw == 0xffff) return Double.NaN;
        double rpm = raw * 0.25d;
        return rpm >= 0.0 && rpm <= 8000.0 ? rpm : Double.NaN;
    }

    /** ICE/Gasoline EMS_01_10ms_3 real engine RPM decoder (CanGEN3Csm.parseEMS_01_10ms_3). */
    public static double decodeIceEngineRpm(byte[] p) {
        if (p == null || p.length != 8) return Double.NaN;
        int raw = ((p[7] & 255) << 8) | (p[6] & 255);
        if (raw == 0xffff) return Double.NaN;
        double rpm = raw * 0.25d;
        return rpm >= 0.0 && rpm <= 8000.0 ? rpm : Double.NaN;
    }

    /** HEV HTCU_04_10ms_1 gear selector decoder. */
    public static int decodeGearSelector(byte[] p) {
        if (p == null || p.length != 8) return -1;
        return (p[5] >>> 4) & 0x0f;
    }

    /** ICE/Gasoline TCU_01_10ms_1 gear selector decoder (CanGEN3Csm.parseTCU_01_10ms_1). */
    public static int decodeIceGearSelector(byte[] p) {
        if (p == null || p.length != 8) return -1;
        return p[4] & 0x0f;
    }

    public void onFrame(HscanFrameDecoder.Frame f) {
        boolean matching = f.sender == 0x0b && f.receiver == 0x8e && f.type == 1 && f.function == 0x8bc7
                && f.canFdHypothesis && f.completeBatch;
        if (catalog != null) catalog.frame(f, matching);
        if (!matching) return;
        long at = f.completedArrivalNs;
        model.stream(at);
        matchingFrames++;
        for (HscanFrameDecoder.Record r : f.records) {
            if (catalog != null) catalog.record(r.micomFunction, r.payloadBytes(), at);
            if (r.length != 8) continue;
            if (iceMode) {
                handleIceRecord(r, at);
            } else {
                handleHevRecord(r, at);
            }
        }
    }

    private void handleHevRecord(HscanFrameDecoder.Record r, long at) {
        switch (r.micomFunction) {
            case FN_CLU_01_1: {
                double kph = decodeCanSpeedKmh(r.payloadBytes());
                if (!Double.isNaN(kph)) { model.canSpeed(Double.valueOf(kph), at); canSpeedRecords++; }
                break;
            }
            case FN_EMS_07_2: {
                byte[] p = r.payloadBytes();
                double realRpm = decodeRealEngineRpm(p);
                if (!Double.isNaN(realRpm)) { model.canRpm(Double.valueOf(realRpm), at); canRpmRecords++; }
                PedalThrottleCandidate pedal = PedalThrottleCandidate.decode(r.micomFunction, p);
                if (pedal != null) { model.pedal(pedal, at); pedalRecords++; }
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
                if (brake != null) { model.chassisBrake(brake, at); esp12Records++; }
                break;
            }
            case FN_HTCU_04_1: {
                int sel = decodeGearSelector(r.payloadBytes());
                if (sel >= 0) { model.selector(sel, at); selectorRecords++; }
                break;
            }
            case FN_SAS_01_1: {
                SteeringCandidate steering = SteeringCandidate.decode(r.micomFunction, r.payloadBytes());
                if (steering != null) { model.steering(steering, at); steeringRecords++; }
                break;
            }
            case FN_YRS_01_2: {
                Esp12Candidate imu = Esp12Candidate.decodeImu(r.micomFunction, r.payloadBytes());
                if (imu != null) { model.chassisImu(imu, at); esp12Records++; }
                break;
            }
            case TpmsCandidate.HEV_FUNCTION: tpms(r, at); break;
            default: break;
        }
    }

    private void handleIceRecord(HscanFrameDecoder.Record r, long at) {
        switch (r.micomFunction) {
            case ICE_FN_CLU_01_1: {
                double kph = decodeCanSpeedKmh(r.payloadBytes());
                if (!Double.isNaN(kph)) { model.canSpeed(Double.valueOf(kph), at); canSpeedRecords++; }
                break;
            }
            case ICE_FN_EMS_01_3: {
                double realRpm = decodeIceEngineRpm(r.payloadBytes());
                if (!Double.isNaN(realRpm)) { model.canRpm(Double.valueOf(realRpm), at); canRpmRecords++; }
                break;
            }
            case ICE_FN_EMS_02_1: {
                TemperatureCandidate temp = TemperatureCandidate.decode(r.micomFunction, r.payloadBytes());
                if (temp != null) {
                    model.thermal(temp, at);
                    thermalRecords++;
                    if (temp.boundaryValue) thermalBoundaryRecords++;
                }
                break;
            }
            case ICE_FN_EMS_02_2: {
                PedalThrottleCandidate pedal = PedalThrottleCandidate.decode(r.micomFunction, r.payloadBytes());
                if (pedal != null) { model.pedal(pedal, at); pedalRecords++; }
                break;
            }
            case ICE_FN_ESC_01_3: {
                Esp12Candidate brake = Esp12Candidate.decodeBrake(r.micomFunction, r.payloadBytes());
                if (brake != null) { model.chassisBrake(brake, at); esp12Records++; }
                break;
            }
            case ICE_FN_TCU_01_1: {
                int sel = decodeIceGearSelector(r.payloadBytes());
                if (sel >= 0) { model.selector(sel, at); selectorRecords++; }
                break;
            }
            case ICE_FN_SAS_01_1: {
                SteeringCandidate steering = SteeringCandidate.decode(r.micomFunction, r.payloadBytes());
                if (steering != null) { model.steering(steering, at); steeringRecords++; }
                break;
            }
            case ICE_FN_YRS_01_2: {
                Esp12Candidate imu = Esp12Candidate.decodeImu(r.micomFunction, r.payloadBytes());
                if (imu != null) { model.chassisImu(imu, at); esp12Records++; }
                break;
            }
            case TpmsCandidate.ICE_FUNCTION: tpms(r, at); break;
            default: break;
        }
    }
}
