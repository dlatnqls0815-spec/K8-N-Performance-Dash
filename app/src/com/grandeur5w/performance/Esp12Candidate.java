package com.grandeur5w.performance;

/**
 * Pure K8 Gen3 CAN-FD chassis decoder combining YRS_01_10ms_2 (IMU G-force)
 * and ESC_01_10ms_3 (12-bit brake pressure bar):
 *  - HEV: IMU 0x0102, Brake 0x007d
 *  - ICE (Gasoline/LPi): IMU 0x00c6, Brake 0x0070
 */
public final class Esp12Candidate {
    public static final int IMU_FUNCTION = 0x0102;       // HEV YRS_01_10ms_2 (canId 0x04c)
    public static final int BRAKE_FUNCTION = 0x007d;     // HEV ESC_01_10ms_3 (canId 0x063)
    public static final int ICE_IMU_FUNCTION = 0x00c6;   // ICE YRS_01_10ms_2 (canId 0x04c)
    public static final int ICE_BRAKE_FUNCTION = 0x0070; // ICE ESC_01_10ms_3 (canId 0x063)
    public static final int LENGTH = 8;
    public static final double STANDARD_GRAVITY = 9.80665d;
    private static final double IMU_SCALE = 0.000127465d;
    private static final double IMU_OFFSET = -4.17677312d;

    public final int longitudinalRaw, lateralRaw, pressureRaw;
    public final int longitudinalStatus, longitudinalDiag, lateralStatus, lateralDiag, pressureStatus, pressureDiag;
    public final int lastByteLow, lastByteHigh;
    public final double longitudinalMps2, lateralMps2, longitudinalG, lateralG, pressureBar;
    public final boolean longitudinalBoundary, lateralBoundary, pressureBoundary;
    public final boolean hasImu, hasPressure;
    public final boolean physicalCalibrationVerified = false, flagPolarityVerified = false;

    private Esp12Candidate(int lonRaw, int latRaw, int presRaw,
                           double lonG, double latG, double presBar,
                           boolean lonBoundary, boolean latBoundary, boolean presBoundary,
                           boolean hasImu, boolean hasPressure) {
        this.longitudinalRaw = lonRaw;
        this.lateralRaw = latRaw;
        this.pressureRaw = presRaw;
        this.longitudinalStatus = 0;
        this.longitudinalDiag = 0;
        this.lateralStatus = 0;
        this.lateralDiag = 0;
        this.pressureStatus = 0;
        this.pressureDiag = 0;
        this.lastByteLow = 0;
        this.lastByteHigh = 0;
        this.longitudinalG = lonG;
        this.lateralG = latG;
        this.longitudinalMps2 = lonG * STANDARD_GRAVITY;
        this.lateralMps2 = latG * STANDARD_GRAVITY;
        this.pressureBar = presBar;
        this.longitudinalBoundary = lonBoundary;
        this.lateralBoundary = latBoundary;
        this.pressureBoundary = presBoundary;
        this.hasImu = hasImu;
        this.hasPressure = hasPressure;
    }

    public int longitudinalFlags() { return hasImu ? (longitudinalStatus | (longitudinalDiag << 1)) : -1; }
    public int lateralFlags() { return hasImu ? (lateralStatus | (lateralDiag << 1)) : -1; }
    public int pressureFlags() { return hasPressure ? (pressureStatus | (pressureDiag << 1)) : -1; }

    public static Esp12Candidate decodeImu(int function, byte[] p) {
        if ((function != IMU_FUNCTION && function != ICE_IMU_FUNCTION) || p == null || p.length != LENGTH) return null;
        int latRaw = ((p[3] & 255) << 8) | (p[2] & 255);
        int lonRaw = ((p[5] & 255) << 8) | (p[4] & 255);
        double latG = latRaw * IMU_SCALE + IMU_OFFSET;
        double lonG = lonRaw * IMU_SCALE + IMU_OFFSET;
        boolean latBound = latRaw == 0 || latRaw == 0xffff || Math.abs(latG) > 2.5d;
        boolean lonBound = lonRaw == 0 || lonRaw == 0xffff || Math.abs(lonG) > 2.5d;
        return new Esp12Candidate(lonRaw, latRaw, -1, lonG, latG, 0.0,
                lonBound, latBound, true, true, false);
    }

    public static Esp12Candidate decodeBrake(int function, byte[] p) {
        if ((function != BRAKE_FUNCTION && function != ICE_BRAKE_FUNCTION) || p == null || p.length != LENGTH) return null;
        int presRaw = ((p[1] & 0x0f) << 8) | (p[0] & 255);
        boolean presBound = presRaw == 0xfff;
        double presBar = presRaw * 0.1d;
        return new Esp12Candidate(-1, -1, presRaw, 0.0, 0.0, presBar,
                true, true, presBound, false, true);
    }

    public static Esp12Candidate decode(int function, byte[] payload) {
        if (function == IMU_FUNCTION || function == ICE_IMU_FUNCTION) return decodeImu(function, payload);
        if (function == BRAKE_FUNCTION || function == ICE_BRAKE_FUNCTION) return decodeBrake(function, payload);
        return null;
    }

    public static Esp12Candidate combine(Esp12Candidate imu, Esp12Candidate brake) {
        if (imu == null && brake == null) return null;
        if (imu != null && brake == null) return imu;
        if (imu == null) return brake;
        return new Esp12Candidate(
                imu.longitudinalRaw, imu.lateralRaw, brake.pressureRaw,
                imu.longitudinalG, imu.lateralG, brake.pressureBar,
                imu.longitudinalBoundary, imu.lateralBoundary, brake.pressureBoundary,
                imu.hasImu, brake.hasPressure);
    }
}
