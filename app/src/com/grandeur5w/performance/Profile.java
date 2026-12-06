package com.grandeur5w.performance;

import android.os.Build;
import com.grandeur5w.systemcompat.FrameworkApprovals;
import com.grandeur5w.systemcompat.FrameworkStateVerifier;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/**
 * Kia K8 Gen5W build guard supporting both:
 *  - K8_GL3_HEV: Kia K8 1.6T Hybrid (6AT, exact V039 build + 7-file SHA-256 verification)
 *  - K8_GL3_ICE: Kia K8 Gasoline / LPi (8AT, Korean Gen5W GL3 non-HEV + canonical framework presence verification)
 */
final class Profile {
    enum Variant { NONE, K8_GL3_HEV, K8_GL3_ICE }

    static Map<String, String> expected() {
        Map<String, String> p = new LinkedHashMap<String, String>();
        p.put("ro.build.fingerprint", "kia/wp_daudioplus_kia_kr/wp_daudioplus_kia_kr:4.4.2/KVT49L/eng.vmadmin.20260902.181250:user/dev-keys");
        p.put("ro.product.name", "wp_daudioplus_gl3hev_kr");
        p.put("ro.build.version.incremental", "eng.vmadmin.20260902.181250");
        p.put("ro.build.version.release", "4.4.2");
        p.put("ro.hardware", "tcc803x");
        p.put("ro.build.product", "GL3HEV.KOR.0000.V039.001.260902");
        return p;
    }

    static Variant classify(Map<String, String> facts, int sdk) {
        if (sdk != 19 || facts == null) return Variant.NONE;
        boolean exactHev = true;
        for (Map.Entry<String, String> e : expected().entrySet()) {
            if (!e.getValue().equals(facts.get(e.getKey()))) {
                exactHev = false;
                break;
            }
        }
        if (exactHev) return Variant.K8_GL3_HEV;

        String fp = facts.get("ro.build.fingerprint");
        String prodName = facts.get("ro.product.name");
        String release = facts.get("ro.build.version.release");
        String hw = facts.get("ro.hardware");
        String buildProd = facts.get("ro.build.product");
        if (fp == null || prodName == null || release == null || hw == null || buildProd == null) {
            return Variant.NONE;
        }
        String prodLower = prodName.toLowerCase(Locale.US);
        String buildUpper = buildProd.toUpperCase(Locale.US);
        boolean isKiaGen5W = "4.4.2".equals(release)
                && "tcc803x".equals(hw)
                && fp.startsWith("kia/wp_daudioplus_kia_kr/");
        boolean isGl3NonHevProduct = prodLower.startsWith("wp_daudioplus_gl3")
                && !prodLower.contains("hev")
                && !prodLower.contains("ev");
        boolean isGl3NonHevBuild = (buildUpper.startsWith("GL3.") || buildUpper.startsWith("GL3_"))
                && !buildUpper.startsWith("GL3HEV");
        if (isKiaGen5W && isGl3NonHevProduct && isGl3NonHevBuild) {
            return Variant.K8_GL3_ICE;
        }
        return Variant.NONE;
    }

    final JSONObject observation = new JSONObject();
    final Variant variant;
    boolean matches;

    Profile() {
        Variant detected = Variant.NONE;
        try {
            Map<String, String> facts = new LinkedHashMap<String, String>();
            Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
            for (String key : expected().keySet()) {
                String actual = String.valueOf(get.invoke(null, key));
                observation.put(key, actual);
                facts.put(key, actual);
            }
            detected = classify(facts, Build.VERSION.SDK_INT);
            observation.put("sdk", Build.VERSION.SDK_INT);
            observation.put("k8_variant", detected.name());
        } catch (Exception e) {
            detected = Variant.NONE;
            try { observation.put("read_error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        variant = detected;
        matches = detected != Variant.NONE;
    }

    boolean isGasoline() { return variant == Variant.K8_GL3_ICE; }
    boolean isHybrid() { return variant == Variant.K8_GL3_HEV; }

    JSONObject verifyFramework() {
        JSONObject result = new JSONObject(), observed = new JSONObject(), diagnostics = new JSONObject();
        FrameworkStateVerifier.Result verified = variant == Variant.K8_GL3_HEV
                ? FrameworkStateVerifier.verify(matches, FrameworkApprovals.MANIFEST)
                : variant == Variant.K8_GL3_ICE
                ? FrameworkStateVerifier.verifyPresence(matches, FrameworkApprovals.REQUIRED_PATHS)
                : FrameworkStateVerifier.verify(false, FrameworkApprovals.MANIFEST);
        try {
            for (Map.Entry<String, String> item : verified.observedSha256.entrySet()) observed.put(item.getKey(), item.getValue());
            for (Map.Entry<String, String> item : verified.diagnostics.entrySet()) diagnostics.put(item.getKey(), item.getValue());
            result.put("ok", verified.ok);
            result.put("variant", variant.name());
            result.put("observed_sha256", observed);
            result.put("framework_state", verified.state);
            result.put("diagnostics", diagnostics);
        } catch (Exception failure) {
            try { result.put("ok", false); result.put("read_error", failure.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return result;
    }
}
