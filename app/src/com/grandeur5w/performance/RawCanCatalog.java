package com.grandeur5w.performance;

/**
 * Pure, bounded catalog of every 8-byte Gen3 CAN-FD record the MICOM forwards (no Android).
 *
 * Purpose: tire pressure, transmission/engine oil temperature and battery voltage are not decoded
 * by the OEM K8 Gen3 parsers (only warning bits), so their byte positions must be found from a real
 * drive. The catalog keeps, per micomFunction: count, first/last arrival, last payload and per-byte
 * min/max/change counts, plus a 1 Hz (on change) time series for the candidate message families.
 * A whole-catalog snapshot is added to the series every 30 s so any other record can be followed too.
 */
final class RawCanCatalog {
    static final int MAX_FN = 0x400;
    static final int SERIES_CAP = 40000;
    private static final long SERIES_PERIOD_NS = 1000000000L;
    private static final long SNAPSHOT_PERIOD_NS = 30000000000L;

    /** HEV (CanGEN3HevMessage) candidate families: TPMS_01, BAT_01, LDC_01, EMS_08, HTCU_07, TCU_03, MDPS_01. */
    static final int[] HEV_WATCH = {0xfc, 0xfd, 0x20, 0x21, 0xd3, 0xd4, 0xd5, 0xd6, 0x66, 0x67, 0x68, 0x69,
            0xc7, 0xc8, 0x10a, 0x10b, 0x10c, 0x10d, 0xe9, 0xea, 0xeb};
    /** ICE (CanGEN3GeneralMessage) candidate families: TPMS_01, BAT_01, EMS_04/05/06, EMSV_16..22, TCU_02/03, MDPS_01. */
    static final int[] ICE_WATCH = {0xc0, 0xc1, 0x20, 0x21, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59,
            0x5a, 0x5b, 0x5c, 0x5d, 0x5e, 0x5f, 0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a, 0x6b, 0x6c,
            0xcd, 0xce, 0xcf, 0xd0, 0xd1, 0xd2, 0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8,
            0xb7, 0xb8, 0xb9, 0xba, 0xbb, 0xbc, 0xbd, 0xbe, 0xa1, 0xa2, 0xa3};

    private static final RawCanCatalog SHARED = new RawCanCatalog();
    static RawCanCatalog shared() { return SHARED; }

    private final long[] count = new long[MAX_FN];
    private final long[] firstAt = new long[MAX_FN];
    private final long[] lastAt = new long[MAX_FN];
    private final long[] seriesAt = new long[MAX_FN];
    private final byte[][] last = new byte[MAX_FN][];
    private final byte[][] lastSeries = new byte[MAX_FN][];
    private final int[][] min = new int[MAX_FN][];
    private final int[][] max = new int[MAX_FN][];
    private final long[][] changes = new long[MAX_FN][];
    private final boolean[] watched = new boolean[MAX_FN];
    private final String[] series = new String[SERIES_CAP];
    private int seriesHead, seriesSize;
    private long seriesDropped, outOfRange, snapshotAt = -1, origin = -1;
    private boolean iceMode;

    synchronized void configure(boolean ice) {
        iceMode = ice;
        java.util.Arrays.fill(watched, false);
        for (int fn : ice ? ICE_WATCH : HEV_WATCH) watched[fn] = true;
    }

    synchronized void clear() {
        java.util.Arrays.fill(count, 0);
        java.util.Arrays.fill(seriesAt, -1);
        for (int i = 0; i < MAX_FN; i++) { last[i] = null; lastSeries[i] = null; min[i] = null; max[i] = null; changes[i] = null; }
        seriesHead = seriesSize = 0;
        seriesDropped = outOfRange = 0;
        snapshotAt = origin = -1;
        headers.clear();
        headerSample.clear();
        lastHeaderKey = -1;
        lastHeaderCount = null;
    }

    synchronized void record(int fn, byte[] p, long at) {
        if (p == null) return;
        if (fn < 0 || fn >= MAX_FN) { outOfRange++; return; }
        if (origin < 0) origin = at;
        int n = p.length;
        if (count[fn] == 0 || last[fn] == null || last[fn].length != n) {
            firstAt[fn] = at;
            min[fn] = new int[n]; max[fn] = new int[n]; changes[fn] = new long[n];
            for (int i = 0; i < n; i++) { min[fn][i] = 255; max[fn][i] = 0; }
            last[fn] = new byte[n];
            seriesAt[fn] = -1;
        }
        byte[] prev = last[fn];
        for (int i = 0; i < n; i++) {
            int v = p[i] & 255;
            if (v < min[fn][i]) min[fn][i] = v;
            if (v > max[fn][i]) max[fn][i] = v;
            if (count[fn] > 0 && prev[i] != p[i]) changes[fn][i]++;
        }
        System.arraycopy(p, 0, prev, 0, n);
        count[fn]++;
        lastAt[fn] = at;
        if (watched[fn] && (seriesAt[fn] < 0 || at - seriesAt[fn] >= SERIES_PERIOD_NS)
                && (lastSeries[fn] == null || !java.util.Arrays.equals(lastSeries[fn], p))) {
            seriesAt[fn] = at;
            lastSeries[fn] = p.clone();
            add(ms(at) + " " + hex3(fn) + " " + ModeBytes.hex(p));
        }
        if (snapshotAt < 0 || at - snapshotAt >= SNAPSHOT_PERIOD_NS) {
            snapshotAt = at;
            StringBuilder sb = new StringBuilder(4096).append(ms(at)).append(" SNAP");
            for (int i = 0; i < MAX_FN; i++) if (last[i] != null) sb.append(' ').append(hex3(i)).append('=').append(ModeBytes.hex(last[i]));
            add(sb.toString());
        }
    }

    private long ms(long at) { return origin < 0 ? 0 : (at - origin) / 1000000L; }

    private void add(String line) {
        int at = (seriesHead + seriesSize) % SERIES_CAP;
        series[at] = line;
        if (seriesSize < SERIES_CAP) seriesSize++;
        else { seriesHead = (seriesHead + 1) % SERIES_CAP; seriesDropped++; }
    }

    static String hex3(int fn) {
        String h = Integer.toHexString(fn);
        return "0x" + (h.length() == 1 ? "00" : h.length() == 2 ? "0" : "") + h;
    }

    private final java.util.LinkedHashMap<String, long[]> headers = new java.util.LinkedHashMap<String, long[]>();
    private final java.util.LinkedHashMap<String, String> headerSample = new java.util.LinkedHashMap<String, String>();

    /** Counts every validated hscan frame by outer header, so non-FD/other batches are visible in the log. */
    private long lastHeaderKey = -1;
    private long[] lastHeaderCount;

    synchronized void frame(HscanFrameDecoder.Frame f, boolean matching) {
        long packed = ((long) f.sender << 40) | ((long) f.receiver << 32) | ((long) f.type << 24) | ((long) f.function << 1) | (f.completeBatch ? 1 : 0);
        if (packed == lastHeaderKey && lastHeaderCount != null) { lastHeaderCount[0]++; return; }
        String key = "s" + Integer.toHexString(f.sender) + " r" + Integer.toHexString(f.receiver) + " t" + Integer.toHexString(f.type)
                + " f" + Integer.toHexString(f.function) + (f.completeBatch ? " batch" : " " + f.payloadKind)
                + (f.batchIssue == null ? "" : " " + f.batchIssue);
        long[] c = headers.get(key);
        if (c == null) {
            if (headers.size() >= 64) { outOfRange++; return; }
            c = new long[1];
            headers.put(key, c);
            if (!matching) { String hex = f.payloadHex(); headerSample.put(key, hex.length() > 96 ? hex.substring(0, 96) : hex); }
        }
        lastHeaderKey = packed;
        lastHeaderCount = c;
        c[0]++;
    }

    synchronized int functions() { int n = 0; for (long c : count) if (c > 0) n++; return n; }
    synchronized long count(int fn) { return fn >= 0 && fn < MAX_FN ? count[fn] : 0; }
    synchronized int seriesSize() { return seriesSize; }

    /** Plain-text dump: catalog table then time series (oldest first). */
    synchronized void dump(StringBuilder out) {
        out.append("# RAW CAN-FD CATALOG (").append(iceMode ? "ICE CanGEN3GeneralMessage" : "HEV CanGEN3HevMessage")
           .append(") functions=").append(functions()).append(" out_of_range=").append(outOfRange).append('\n');
        out.append("# frame headers (count, first payload sample)\n");
        for (java.util.Map.Entry<String, long[]> e : headers.entrySet()) {
            String sample = headerSample.get(e.getKey());
            out.append(e.getKey()).append(" x").append(e.getValue()[0]);
            if (sample != null) out.append(' ').append(sample);
            out.append('\n');
        }
        out.append("# fn count first_ms last_ms last_hex | per-byte min-max/changes\n");
        for (int fn = 0; fn < MAX_FN; fn++) {
            if (count[fn] == 0 || last[fn] == null) continue;
            out.append(hex3(fn)).append(watched[fn] ? "*" : " ").append(' ').append(count[fn]).append(' ')
               .append(ms(firstAt[fn])).append(' ').append(ms(lastAt[fn])).append(' ').append(ModeBytes.hex(last[fn])).append(" |");
            for (int i = 0; i < last[fn].length; i++)
                out.append(' ').append(min[fn][i]).append('-').append(max[fn][i]).append('/').append(changes[fn][i]);
            out.append('\n');
        }
        out.append("# TIME SERIES (ms fn hex; '*' families at 1 Hz on change, SNAP every 30 s) size=").append(seriesSize)
           .append(" dropped=").append(seriesDropped).append('\n');
        for (int i = 0; i < seriesSize; i++) out.append(series[(seriesHead + i) % SERIES_CAP]).append('\n');
    }
}
