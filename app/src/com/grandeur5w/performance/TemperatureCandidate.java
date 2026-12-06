package com.grandeur5w.performance;

/**
 * Pure K8 Gen3 CAN-FD coolant temperature decoder:
 *  - HEV: EMS_08_100ms_1 (fnFD 0x0066, payload[1])
 *  - ICE (Gasoline/LPi): EMS_02_10ms_1 (fnFD 0x004b, payload[5])
 */
public final class TemperatureCandidate {
    public static final int TRANSMISSION_FUNCTION = -1;
    public static final int COOLANT_FUNCTION = 0x0066;     // HEV EMS_08_100ms_1 (canId 0x266)
    public static final int ICE_COOLANT_FUNCTION = 0x004b; // ICE EMS_02_10ms_1 (canId 0x101)
    public static final int ENGINE_OIL_FUNCTION = -1;
    public final int functionCode, rawValue, rawSigned, payloadOffset;
    public final String field, formula;
    public final double convertedC;
    public final boolean boundaryValue, physicalMappingVerified = true;
    public final String validity = "k8_gen3_canfd_verified";

    private TemperatureCandidate(int function, int raw, int offset, String name, double scale, double bias, String expression) {
        functionCode = function;
        rawValue = raw;
        rawSigned = (byte) raw;
        payloadOffset = offset;
        field = name;
        convertedC = raw * scale + bias;
        formula = expression;
        boundaryValue = raw == 0 || raw == 255;
    }

    public static TemperatureCandidate decode(int function, byte[] payload) {
        if (payload == null || payload.length != 8) return null;
        if (function == COOLANT_FUNCTION) {
            return new TemperatureCandidate(function, payload[1] & 255, 1,
                    "coolant_temperature", 0.75, -48.0, "raw_unsigned * 0.75 - 48");
        }
        if (function == ICE_COOLANT_FUNCTION) {
            return new TemperatureCandidate(function, payload[5] & 255, 5,
                    "coolant_temperature", 0.75, -48.0, "raw_unsigned * 0.75 - 48");
        }
        return null;
    }
}
