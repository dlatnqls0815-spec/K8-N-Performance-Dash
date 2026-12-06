package com.grandeur5w.performance;

import org.json.JSONArray;
import org.json.JSONObject;

/** Compact UI-only protocol v15 (K8 HEV 6AT + Gasoline 8AT, independent modes, EV/V-RPM, vehicleLabel). */
final class UiPayload {
    static final int VERSION = 15;

    static final class ModeState {
        final String mode, engineMode, steeringMode, suspensionMode;
        final boolean live, initial;
        final long leaseMs, eventMs;

        ModeState(String mode, boolean live, long leaseMs, boolean initial, long eventMs) {
            this(mode, defaultEngine(mode), defaultTwoStep(mode), defaultTwoStep(mode), live, leaseMs, initial, eventMs);
        }

        ModeState(String mode, String engineMode, String steeringMode, String suspensionMode,
                  boolean live, long leaseMs, boolean initial, long eventMs) {
            this.mode = mode;
            this.engineMode = engineMode;
            this.steeringMode = steeringMode;
            this.suspensionMode = suspensionMode;
            this.live = live;
            this.leaseMs = leaseMs;
            this.initial = initial;
            this.eventMs = eventMs;
        }

        boolean engineSport() {
            return live && ("SPORT".equals(engineMode) || "SPORT".equals(mode) || "SPORT+".equals(mode));
        }

        private static String defaultEngine(String m) {
            if ("SPORT".equals(m) || "SPORT+".equals(m)) return "SPORT";
            if ("ECO".equals(m)) return "ECO";
            if ("SMART".equals(m)) return "SMART";
            if ("NORMAL".equals(m) || "COMFORT".equals(m)) return "NORMAL";
            return null;
        }

        private static String defaultTwoStep(String m) {
            if ("SPORT".equals(m) || "SPORT+".equals(m)) return "SPORT";
            if (m != null) return "NORMAL";
            return null;
        }
    }

    static final class Encoder {
        private final StringBuilder out = new StringBuilder(960);
        private boolean first;
        private final String[] quotedInput = new String[7], quotedJson = new String[7];

        private void separator() { if (first) first = false; else out.append(','); }

        private void value(Double value) {
            separator();
            if (value == null) out.append("null");
            else {
                double d = value.doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d)) throw new IllegalArgumentException("Non-finite UI value");
                if (d == Math.rint(d) && Math.abs(d) < 1e15) out.append((long) d);
                else out.append(Double.toString(d));
            }
        }

        private void value(int value) { separator(); out.append(value); }
        private void value(long value) { separator(); out.append(value); }
        private void value(boolean value) { separator(); out.append(value); }

        private static String quoteJson(String s) {
            StringBuilder sb = new StringBuilder(s.length() + 4);
            sb.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '"' || c == '\\') sb.append('\\').append(c);
                else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                else sb.append(c);
            }
            return sb.append('"').toString();
        }

        private void text(String value, int slot) {
            separator();
            if (value == null) { out.append("null"); return; }
            if (!value.equals(quotedInput[slot])) {
                quotedJson[slot] = quoteJson(value);
                quotedInput[slot] = value;
            }
            out.append(quotedJson[slot]);
        }

        String encode(LiveModel.Snapshot s, Double reference, ModeState mode, int epoch, long wall) {
            out.setLength(0);
            out.append("{\"v\":").append(VERSION).append(",\"e\":").append(epoch).append(",\"t\":").append(wall).append(",\"d\":[");
            first = true;
            value(s.speed); value(s.rpm); value(s.outside); value(s.transmission); value(s.coolant); value(s.engineOil); value(s.voltage);
            text(s.gear, 0); text(s.gearMode, 1);
            for (int i = 0; i < 4; i++) value(s.pressures[i]);
            value(s.tireUnit);
            value(s.pedal); value(s.pedalRaw); value(s.steering); value(s.steeringRaw); value(s.steeringAgeMs);
            value(s.chassis.longitudinalG); value(s.chassis.lateralG); value(s.chassis.brakeBar);
            value(s.chassis.longitudinalMps2); value(s.chassis.lateralMps2);
            value(s.chassis.longitudinalRaw); value(s.chassis.lateralRaw); value(s.chassis.pressureRaw);
            value(s.chassis.longitudinalFlags); value(s.chassis.lateralFlags); value(s.chassis.pressureFlags);
            value(s.chassis.ageMs);
            value(true); value(false);
            value(PressureRatio.validReference(reference) ? reference : null);
            value(PressureRatio.percent(s.chassis.brakeBar, reference));
            separator(); out.append("\"user_reference_pressure\"");
            value(false); value(s.streamLive);
            text(mode == null ? null : mode.mode, 2);
            value(mode != null && mode.live);
            // K8 additions (indices 40..47)
            text(mode == null ? null : mode.engineMode, 3);
            text(mode == null ? null : mode.steeringMode, 4);
            text(mode == null ? null : mode.suspensionMode, 5);
            value(s.evActive);
            value(s.rpmVirtual);
            value(s.virtualRpm);
            value(s.realRpm);
            text(s.vehicleLabel, 6);
            out.append("],\"l\":[");
            first = true;
            for (long remaining : s.remainingMs) value(remaining);
            value(mode != null && mode.live ? mode.leaseMs : 0);
            out.append(']');
            if (mode != null) out.append(",\"b\":").append(mode.initial).append(",\"m\":").append(mode.eventMs);
            return out.append('}').toString();
        }
    }

    static final String[] FIELDS = {
            "speed", "rpm", "outside", "transmission", "coolant", "engineOil", "voltage",
            "gear", "gearMode", "pressureFL", "pressureFR", "pressureRL", "pressureRR", "tireUnitRaw",
            "pedal", "pedalRaw", "steering", "steeringRaw", "steeringAgeMs",
            "longitudinalG", "lateralG", "brakePressureBar", "longitudinalMps2", "lateralMps2",
            "esp12LongRaw", "esp12LatRaw", "esp12PressureRaw", "esp12LongFlags", "esp12LatFlags", "esp12PressureFlags",
            "esp12AgeMs", "esp12ReferenceOnly", "esp12CalibrationVerified",
            "brakeReferenceBar", "brakePressureRatioPercent", "brakeRatioSource", "brakeRatioIsPedalPosition",
            "streamLive", "driveMode", "driveModeLive",
            "engineMode", "steeringMode", "suspensionMode", "evActive", "rpmVirtual", "virtualRpm", "realRpm", "vehicleLabel"
    };

    static JSONObject pack(LiveModel.Snapshot s, Double reference, String mode, boolean modeLive,
                           long modeLeaseMs, int epoch, long wall) {
        return pack(s, reference, new ModeState(mode, modeLive, modeLeaseMs, false, -1), epoch, wall);
    }

    static JSONObject pack(LiveModel.Snapshot s, Double reference, ModeState mode, int epoch, long wall) {
        JSONArray data = new JSONArray();
        Object[] values = {
                s.speed, s.rpm, s.outside, s.transmission, s.coolant, s.engineOil, s.voltage,
                s.gear, s.gearMode, s.pressures[0], s.pressures[1], s.pressures[2], s.pressures[3], s.tireUnit,
                s.pedal, s.pedalRaw, s.steering, s.steeringRaw, s.steeringAgeMs,
                s.chassis.longitudinalG, s.chassis.lateralG, s.chassis.brakeBar, s.chassis.longitudinalMps2, s.chassis.lateralMps2,
                s.chassis.longitudinalRaw, s.chassis.lateralRaw, s.chassis.pressureRaw,
                s.chassis.longitudinalFlags, s.chassis.lateralFlags, s.chassis.pressureFlags,
                s.chassis.ageMs, true, false,
                PressureRatio.validReference(reference) ? reference : null,
                PressureRatio.percent(s.chassis.brakeBar, reference), "user_reference_pressure", false,
                s.streamLive, mode == null ? null : mode.mode, mode != null && mode.live,
                mode == null ? null : mode.engineMode, mode == null ? null : mode.steeringMode, mode == null ? null : mode.suspensionMode,
                s.evActive, s.rpmVirtual, s.virtualRpm, s.realRpm, s.vehicleLabel
        };
        for (Object value : values) data.put(value == null ? JSONObject.NULL : value);
        JSONArray leases = new JSONArray();
        for (long value : s.remainingMs) leases.put(value);
        leases.put(mode != null && mode.live ? mode.leaseMs : 0);
        JSONObject packet = new JSONObject();
        try {
            packet.put("v", VERSION);
            packet.put("e", epoch);
            packet.put("t", wall);
            packet.put("d", data);
            packet.put("l", leases);
        } catch (Exception ignored) { }
        return packet;
    }
}
