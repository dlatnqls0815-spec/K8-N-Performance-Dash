package com.grandeur5w.performance;

/**
 * Pure K8 Gen3 CAN-FD 10-bit accelerator pedal decoder:
 *  - HEV: EMS_07_10ms_2 (fnFD 0x0063)
 *  - ICE (Gasoline/LPi): EMS_02_10ms_2 (fnFD 0x004c)
 */
public final class PedalThrottleCandidate {
    public static final int PEDAL_FUNCTION = 0x0063;     // HEV EMS_07_10ms_2 (canId 0x107)
    public static final int ICE_PEDAL_FUNCTION = 0x004c; // ICE EMS_02_10ms_2 (canId 0x102)
    public static final int INVALID_RAW = 0x3FF;
    public final String field = "pedal", unit = "%",
            formula = "min(100, raw_unsigned10 * 0.09784)",
            mappingStatus;
    public final int functionCode, rawValue, rawOffset;
    public final Double candidate;
    public final boolean boundaryValue, physicalMappingVerified = true;
    public final String validity = "10bit_0x3ff_invalid_gate";

    private PedalThrottleCandidate(int function, int raw, int offset, String status) {
        functionCode = function;
        rawValue = raw;
        rawOffset = offset;
        mappingStatus = status;
        boundaryValue = rawValue == INVALID_RAW;
        candidate = boundaryValue ? null : Double.valueOf(Math.min(100.0, rawValue * 0.09784d));
    }

    public static PedalThrottleCandidate decode(int function, byte[] p) {
        if (p == null || p.length != 8) return null;
        if (function == PEDAL_FUNCTION) {
            int raw = ((p[6] & 1) << 9) | ((p[5] & 255) << 1) | ((p[4] & 255) >>> 7);
            return new PedalThrottleCandidate(function, raw, 4, "K8_GEN3_EMS_07_10ms_2_10bit_pedal");
        }
        if (function == ICE_PEDAL_FUNCTION) {
            int raw = ((p[4] & 0x03) << 8) | (p[3] & 255);
            return new PedalThrottleCandidate(function, raw, 3, "K8_GEN3_EMS_02_10ms_2_10bit_pedal");
        }
        return null;
    }
}
