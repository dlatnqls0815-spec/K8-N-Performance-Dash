package com.grandeur5w.performance;

/** Pure K8 GL3HEV Gen3 CAN-FD EMS_07_10ms_2 10-bit accelerator pedal decoder (fixes OEM 50% cap bug). */
public final class PedalThrottleCandidate {
    public static final int PEDAL_FUNCTION = 0x0063; // EMS_07_10ms_2 (canId 0x107)
    public static final int INVALID_RAW = 0x3FF;
    public final String field = "pedal", unit = "%",
            formula = "min(100, raw_unsigned10 * 0.09784)",
            mappingStatus = "K8_GEN3_EMS_07_10ms_2_10bit_pedal";
    public final int functionCode, rawValue, rawOffset = 4;
    public final Double candidate;
    public final boolean boundaryValue, physicalMappingVerified = true;
    public final String validity = "10bit_0x3ff_invalid_gate";

    private PedalThrottleCandidate(byte[] p) {
        functionCode = PEDAL_FUNCTION;
        rawValue = ((p[6] & 1) << 9) | ((p[5] & 255) << 1) | ((p[4] & 255) >>> 7);
        boundaryValue = rawValue == INVALID_RAW;
        candidate = boundaryValue ? null : Double.valueOf(Math.min(100.0, rawValue * 0.09784d));
    }

    public static PedalThrottleCandidate decode(int function, byte[] payload) {
        if (function != PEDAL_FUNCTION || payload == null || payload.length != 8) return null;
        return new PedalThrottleCandidate(payload);
    }
}
