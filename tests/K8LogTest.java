package com.grandeur5w.performance;

/** Host-JVM checks for 1.2.1-k8: raw CAN log catalog, TPMS candidate gating, K8 drive mode coding. */
public final class K8LogTest {
    private static int checks;

    private static void ck(boolean cond, String why) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + why);
    }

    private static byte[] frame(int[][] records) {
        byte[] raw = new byte[264];
        raw[0] = (byte) 0xff; raw[1] = 0x0b; raw[2] = (byte) 0x8e; raw[3] = 0x01;
        raw[4] = (byte) 0x8b; raw[5] = (byte) 0xc7; raw[6] = 0x01; raw[7] = 0x00;
        raw[8] = (byte) 0xc7; raw[9] = (byte) records.length; raw[10] = 0;
        int at = 11;
        for (int[] rec : records) {
            raw[at++] = (byte) (rec[0] >>> 8); raw[at++] = (byte) rec[0]; raw[at++] = 8;
            for (int i = 0; i < 8; i++) raw[at++] = (byte) rec[i + 1];
        }
        raw[263] = (byte) HscanFrameDecoder.xor8(raw, 0, 263);
        return raw;
    }

    private static LiveModel.Snapshot feed(boolean ice, int[] tpms, RawCanCatalog catalog) {
        LiveModel m = new LiveModel();
        m.setIceMode(ice);
        m.tireUnit(0, 1000L);
        VerifiedGearConsumer c = new VerifiedGearConsumer(m, ice, catalog);
        HscanFrameDecoder d = new HscanFrameDecoder(true, c);
        int fn = ice ? TpmsCandidate.ICE_FUNCTION : TpmsCandidate.HEV_FUNCTION;
        int[] rec = new int[9];
        rec[0] = fn;
        System.arraycopy(tpms, 0, rec, 1, 8);
        int other = ice ? 0x20 : 0x20; // BAT_01_10ms_1 in both tables (watched, not decoded)
        byte[] f = frame(new int[][]{rec, {other, 1, 2, 3, 4, 5, 6, 7, 8}});
        ck(d.feed(f, 0, f.length, 1000L), "frame accepted");
        return m.snapshot(1100L);
    }

    public static void main(String[] args) {
        // TPMS candidate: plausible set of four pressures is shown (HEV and ICE function codes).
        RawCanCatalog cat = new RawCanCatalog();
        LiveModel.Snapshot s = feed(false, new int[]{0x12, 0x34, 0x05, 0x00, 36, 35, 34, 35}, cat);
        ck(s.pressures[0] != null && s.pressures[0] == 36.0 && s.pressures[3] == 35.0, "HEV TPMS candidate FL..RR");
        ck(s.pressureStatus == 1, "HEV TPMS plausible status");
        s = feed(true, new int[]{0, 0, 0, 0, 33, 33, 32, 32}, new RawCanCatalog());
        ck(s.pressures[1] != null && s.pressures[1] == 33.0, "ICE TPMS candidate");
        // Implausible bytes are kept raw but never shown.
        s = feed(false, new int[]{0, 0, 0, 0, 200, 3, 255, 0}, new RawCanCatalog());
        ck(s.pressures[0] == null && s.pressures[2] == null, "implausible TPMS hidden");
        ck(s.pressureRaw[0] == 200, "implausible TPMS raw kept for the log");
        s = feed(false, new int[]{0, 0, 0, 0, 20, 50, 35, 35}, new RawCanCatalog());
        ck(s.pressures[0] == null, "TPMS spread too large hidden");
        // Wrong variant function code is ignored.
        ck(TpmsCandidate.decode(TpmsCandidate.ICE_FUNCTION, false, new byte[8]) == null, "HEV ignores ICE TPMS code");

        // Catalog keeps every record and the watched families' time series.
        ck(cat.count(TpmsCandidate.HEV_FUNCTION) == 1 && cat.count(0x20) == 1, "catalog counts records");
        ck(cat.functions() == 2, "catalog function count");
        StringBuilder dump = new StringBuilder();
        cat.dump(dump);
        String text = dump.toString();
        ck(text.contains("0x0fc* 1 "), "catalog row for watched TPMS");
        ck(text.contains("0x020* 1 0 0 0102030405060708"), "catalog row for BAT_01 with hex");
        ck(text.contains(" SNAP "), "snapshot line");
        ck(text.contains("sb r8e t1 f8bc7 batch"), "frame header counted");
        // Same payload within 1 s is not repeated in the series; a change after 1 s is.
        RawCanCatalog c2 = new RawCanCatalog();
        c2.configure(false);
        byte[] p = {1, 2, 3, 4, 5, 6, 7, 8};
        c2.record(0x20, p, 0L);
        c2.record(0x20, p, 500000000L);
        int base = c2.seriesSize();
        p[7] = 9;
        c2.record(0x20, p, 600000000L);
        ck(c2.seriesSize() == base, "rate limited inside 1 s");
        c2.record(0x20, p, 1600000000L);
        ck(c2.seriesSize() == base + 1, "changed payload after 1 s logged");
        c2.record(0x3ff, p, 1700000000L);
        c2.record(0x400, p, 1700000000L);
        c2.record(-1, p, 1700000000L);
        ck(c2.count(0x3ff) == 1 && c2.functions() == 2, "out-of-range codes ignored");
        for (int i = 0; i < RawCanCatalog.SERIES_CAP + 50; i++) c2.record(0x20, new byte[]{(byte) i, 0, 0, 0, 0, 0, 0, (byte) (i >> 8)}, 2000000000L + i * 1000000000L);
        ck(c2.seriesSize() == RawCanCatalog.SERIES_CAP, "series bounded");

        // Diagnostic ring is bounded by lines and characters.
        DiagRing ring = new DiagRing();
        for (int i = 0; i < DiagRing.LINES + 10; i++) ring.add("line " + i);
        ck(ring.size() == DiagRing.LINES, "ring bounded by lines");
        StringBuilder rd = new StringBuilder();
        ring.dump(rd);
        ck(rd.indexOf("line 10\n") >= 0 && rd.indexOf("line 9\n") < 0, "ring keeps newest");
        DiagRing big = new DiagRing();
        StringBuilder chunk = new StringBuilder();
        for (int i = 0; i < 19000; i++) chunk.append('x');
        for (int i = 0; i < 400; i++) big.add(chunk.toString());
        ck(big.size() <= DiagRing.CHAR_BUDGET / 19000 + 1, "ring bounded by characters");

        // K8 reports the newer drive mode coding even if getCANDBGeneration says 0.
        ModeLatch latch = new ModeLatch();
        latch.generationLevel(0);
        latch.accept(1, 6, 0, 5, 5, 2, 100L);
        ck("MY DRIVE".equals(latch.value(true)), "gen 0: raw 6 is MY DRIVE");
        ck("SPORT".equals(latch.suspensionMode(true)) && "NORMAL".equals(latch.steeringMode(true)), "gen 0: My Drive feedback cards");
        latch.accept(1, 3, 0, 0, 0, 0, 200L);
        ck("SPORT".equals(latch.value(true)) && "SPORT".equals(latch.steeringMode(true)), "gen 0: raw 3 is SPORT, not SPORT+");
        latch.accept(1, 1, 0, 0, 0, 0, 300L);
        ck("NORMAL".equals(latch.value(true)) && "NORMAL".equals(latch.suspensionMode(true)), "gen 0: raw 1 is NORMAL");
        latch.generationLevel(-1);
        latch.accept(1, 2, -1, 0, 0, 0, 400L);
        ck("ECO".equals(latch.value(true)), "generation read failure still maps K8 modes");

        System.out.println("PASS K8LogTest checks=" + checks);
    }
}
