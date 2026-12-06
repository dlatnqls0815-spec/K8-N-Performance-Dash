package com.grandeur5w.performance;

/** Pure K8 GL3HEV Gen3 CAN-FD SAS_01_10ms_1 steering angle decoder (bytes 3..4 signed LE16 * 0.1 deg). */
public final class SteeringCandidate {
    public static final int FUNCTION = 0x00f7; // SAS_01_10ms_1 (canId 0x126)
    public static final int LENGTH = 8;
    public final String field = "steering", unit = "deg",
            formula = "((short)LE16(payload[3..4])) * 0.1d";
    public final String mappingStatus;
    public final int functionCode = FUNCTION, rawValue, signedRaw, speedRaw, statusRaw, trailingRaw;
    public final Double candidate;
    public final boolean boundaryValue, oemCacheWouldUpdate, physicalMappingVerified = true;

    private SteeringCandidate(byte[] p) {
        rawValue = ((p[4] & 255) << 8) | (p[3] & 255);
        signedRaw = (short) rawValue;
        candidate = Double.valueOf(signedRaw * 0.1d);
        speedRaw = p[5] & 255;
        statusRaw = p[6] & 255;
        trailingRaw = p[7] & 255;
        boundaryValue = rawValue == 0x7fff || rawValue == 0x8000;
        oemCacheWouldUpdate = rawValue != 0;
        mappingStatus = "K8_GEN3_SAS_01_10ms_1_signed_tenth_degree";
    }

    public static SteeringCandidate decode(int function, byte[] payload) {
        return function == FUNCTION && payload != null && payload.length == LENGTH
                ? new SteeringCandidate(payload) : null;
    }
}
