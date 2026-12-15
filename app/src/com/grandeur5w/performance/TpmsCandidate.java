package com.grandeur5w.performance;

/**
 * K8 Gen3 CAN-FD TPMS_01_200ms_1 tire pressure CANDIDATE (HEV fnFD 0x00fc, ICE fnFD 0x00c0).
 *
 * What is known (OEM CanGEN3Csm.parseTPMS_01_200ms_1, offline): bytes 0..2 are CRC/alive counter and
 * byte 3 holds four 2-bit per-wheel low-pressure flags. The OEM code does not read pressures at all.
 * Hypothesis (same order as the classic TPMS11 record the Grandeur used): bytes 4..7 = FL, FR, RL, RR raw psi.
 * Not verified on a car; values are only accepted when all four look like real tire pressures.
 */
public final class TpmsCandidate {
    public static final int HEV_FUNCTION = 0x00fc;
    public static final int ICE_FUNCTION = 0x00c0;
    public static final int MIN_PSI = 15, MAX_PSI = 60, MAX_SPREAD = 12;
    public final int functionCode, flags;
    public final int[] slots = new int[4];
    public final boolean plausible;

    private TpmsCandidate(int fn, byte[] p) {
        functionCode = fn;
        flags = p[3] & 255;
        int lo = 255, hi = 0;
        boolean inRange = true;
        for (int i = 0; i < 4; i++) {
            int v = p[4 + i] & 255;
            slots[i] = v;
            if (v < MIN_PSI || v > MAX_PSI) inRange = false;
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        plausible = inRange && hi - lo <= MAX_SPREAD;
    }

    public static TpmsCandidate decode(int function, boolean iceMode, byte[] payload) {
        int expected = iceMode ? ICE_FUNCTION : HEV_FUNCTION;
        return function == expected && payload != null && payload.length == 8 ? new TpmsCandidate(function, payload) : null;
    }
}
