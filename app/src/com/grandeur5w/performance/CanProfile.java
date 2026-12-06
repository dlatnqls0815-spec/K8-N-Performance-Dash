package com.grandeur5w.performance;

import android.content.Context;
import java.util.Map;

/** Observed Kia K8 Gen3 CAN-FD/VCRM profile (HEV 6AT and Gasoline/LPi ICE 8AT). */
final class CanProfile {
    static boolean matches(Context context, Map<String, Object> conf) {
        return matches(context, conf, Profile.Variant.K8_GL3_HEV);
    }

    static boolean matches(Context context, Map<String, Object> conf, Profile.Variant variant) {
        if (variant == null || variant == Profile.Variant.NONE) return false;
        try {
            Map<?, ?> gen = (Map<?, ?>) conf.get("derived_gen3can");
            if (!"derived".equals(gen.get("status")) || !Integer.valueOf(1).equals(gen.get("value"))) return false;
            Map<?, ?> features = (Map<?, ?>) conf.get("oem_features");
            if (!feature(features, "com.hkmc.software.vcrm", true)) return false;
            boolean expectHev = variant == Profile.Variant.K8_GL3_HEV;
            if (!feature(features, "com.hkmc.hardware.hev", expectHev)) return false;
            for (String key : new String[]{
                    "com.hkmc.hardware.phev",
                    "com.hkmc.hardware.ev",
                    "com.hkmc.hardware.ev2",
                    "com.hkmc.software.can_support.only_support_mm_can"}) {
                if (!feature(features, key, false)) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean feature(Map<?, ?> values, String key, boolean expected) {
        Object entry = values.get(key);
        return entry instanceof Map
                && Boolean.TRUE.equals(((Map<?, ?>) entry).get("ok"))
                && Boolean.valueOf(expected).equals(((Map<?, ?>) entry).get("value"));
    }
}
