package com.grandeur5w.performance;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/**
 * "로그 저장" button: writes one text file with the dashboard samples/events, the raw CAN-FD catalog
 * and time series, to the first writable USB stick, else internal storage. Read-only toward the car.
 */
final class LogSaver {
    private static final SimpleDateFormat STAMP = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat FILE = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);

    static synchronized String stamp() { return STAMP.format(new Date()); }

    static final class Result {
        final File file; final boolean usb; final long bytes;
        Result(File f, boolean u, long b) { file = f; usb = u; bytes = b; }
    }

    static Result save(Context context, JSONObject current, String status) throws IOException {
        StringBuilder text = new StringBuilder(1 << 20);
        text.append("K8 N Performance Dash log ").append(BuildInfo.VERSION).append('\n');
        text.append("saved ").append(stamp()).append(" · build ").append(Build.DISPLAY).append(" · product ").append(Build.PRODUCT)
            .append(" · device ").append(Build.DEVICE).append('\n');
        text.append("status ").append(status == null ? "-" : status).append('\n');
        text.append("# CURRENT\n").append(current == null ? "{}" : current.toString()).append('\n');
        DiagRing.shared().dump(text);
        RawCanCatalog.shared().dump(text);
        byte[] bytes = text.toString().getBytes("UTF-8");
        String name;
        synchronized (LogSaver.class) { name = "K8-NPerf-log-" + FILE.format(new Date()) + ".txt"; }

        for (File dir : usbCandidates()) {
            File out = new File(dir, name);
            try { write(out, bytes); return new Result(out, true, bytes.length); }
            catch (IOException ignored) { out.delete(); }
        }
        ArrayList<File> local = new ArrayList<File>();
        File sd = Environment.getExternalStorageDirectory();
        if (sd != null) local.add(new File(sd, "N_PERFORMANCE_LOG"));
        File own = context.getExternalFilesDir(null);
        if (own != null) local.add(own);
        local.add(context.getFilesDir());
        IOException last = null;
        for (File dir : local) {
            if (!dir.isDirectory() && !dir.mkdirs()) continue;
            File out = new File(dir, name);
            try { write(out, bytes); return new Result(out, false, bytes.length); }
            catch (IOException e) { last = e; out.delete(); }
        }
        throw last != null ? last : new IOException("저장할 곳 없음");
    }

    private static void write(File out, byte[] bytes) throws IOException {
        FileOutputStream stream = new FileOutputStream(out, false);
        try { stream.write(bytes); stream.flush(); stream.getFD().sync(); }
        finally { stream.close(); }
        if (out.length() != bytes.length) throw new IOException("size mismatch");
    }

    /** Mounted USB roots: FUSE /storage/usbN first (writable with sdcard_rw), then other mounts that look like USB. */
    static ArrayList<File> usbCandidates() {
        ArrayList<String> mounts = new ArrayList<String>();
        BufferedReader in = null;
        try {
            in = new BufferedReader(new FileReader("/proc/mounts"));
            String line;
            while ((line = in.readLine()) != null) {
                String[] f = line.split(" ");
                if (f.length < 2) continue;
                String m = f[1];
                if (m.toLowerCase(Locale.US).contains("usb") && !mounts.contains(m)) mounts.add(m);
            }
        } catch (IOException ignored) {
        } finally { if (in != null) try { in.close(); } catch (IOException ignored) { } }
        ArrayList<File> out = new ArrayList<File>();
        for (String m : mounts) if (m.startsWith("/storage/")) out.add(new File(m));
        for (int i = 0; i < 4; i++) {
            String m = "/storage/usb" + i;
            if (mounts.contains(m)) continue;
            File f = new File(m);
            if (f.isDirectory() && f.canWrite()) out.add(f);
        }
        for (String m : mounts) if (!m.startsWith("/storage/")) out.add(new File(m));
        return out;
    }
}
