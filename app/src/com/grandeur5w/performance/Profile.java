package com.grandeur5w.performance;

import android.os.Build;
import java.lang.reflect.Method;
import com.grandeur5w.systemcompat.FrameworkStateVerifier;
import com.grandeur5w.systemcompat.FrameworkApprovals;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/** Exact observed build guard, checked before any service lookup. */
final class Profile {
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
    final JSONObject observation = new JSONObject();
    boolean matches;

    Profile() {
        matches = Build.VERSION.SDK_INT == 19;
        try {
            Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
            for (Map.Entry<String, String> p : expected().entrySet()) {
                String actual = String.valueOf(get.invoke(null, p.getKey()));
                observation.put(p.getKey(), actual);
                if (!p.getValue().equals(actual)) matches = false;
            }
            observation.put("sdk", Build.VERSION.SDK_INT);
        } catch (Exception e) {
            matches = false;
            try { observation.put("read_error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
    }

    JSONObject verifyFramework() {
        JSONObject result=new JSONObject(),observed=new JSONObject(),diagnostics=new JSONObject();
        FrameworkStateVerifier.Result verified=FrameworkStateVerifier.verify(matches,FrameworkApprovals.MANIFEST);
        try {
            for(Map.Entry<String,String> item:verified.observedSha256.entrySet())observed.put(item.getKey(),item.getValue());
            for(Map.Entry<String,String> item:verified.diagnostics.entrySet())diagnostics.put(item.getKey(),item.getValue());
            result.put("ok",verified.ok);result.put("observed_sha256",observed);
            result.put("framework_state",verified.state);result.put("diagnostics",diagnostics);
        }catch(Exception failure){
            try{result.put("ok",false);result.put("read_error",failure.getClass().getSimpleName());}catch(Exception ignored){}
        }
        return result;
    }
}
