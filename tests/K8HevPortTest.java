package com.grandeur5w.performance;

import com.grandeur5w.systemcompat.FrameworkApprovals;
import java.util.HashMap;
import java.util.Map;

/** Comprehensive host-JVM verification suite for Kia K8 GL3HEV 1.6T Hybrid port. */
public final class K8HevPortTest {
    private static int checks;

    private static void ck(boolean cond, String why) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + why);
    }

    private static byte[] buildCanFdFrame(int[][] records) {
        // records[i] = {fn16, b0, b1, b2, b3, b4, b5, b6, b7}
        byte[] raw = new byte[264];
        raw[0] = (byte) 0xff;
        raw[1] = 0x0b;
        raw[2] = (byte) 0x8e;
        raw[3] = 0x01;
        raw[4] = (byte) 0x8b;
        raw[5] = (byte) 0xc7;
        raw[6] = 0x01;
        raw[7] = 0x00;
        raw[8] = (byte) 0xc7;
        raw[9] = (byte) (records.length & 255);
        raw[10] = (byte) ((records.length >>> 8) & 255);
        int at = 11;
        for (int[] rec : records) {
            raw[at++] = (byte) ((rec[0] >>> 8) & 255);
            raw[at++] = (byte) (rec[0] & 255);
            raw[at++] = 8;
            for (int i = 0; i < 8; i++) raw[at++] = (byte) (rec[i + 1] & 255);
        }
        raw[263] = (byte) HscanFrameDecoder.xor8(raw, 0, 263);
        return raw;
    }

    private static void testIdentityAndManifest() {
        Map<String, String> exp = Profile.expected();
        ck("GL3HEV.KOR.0000.V039.001.260902".equals(exp.get("ro.build.product")), "K8 build product");
        ck("wp_daudioplus_gl3hev_kr".equals(exp.get("ro.product.name")), "K8 product name");
        ck("tcc803x".equals(exp.get("ro.hardware")), "K8 tcc803x hardware");
        ck(FrameworkApprovals.MANIFEST != null, "K8 framework manifest present");
    }

    private static void testVirtualRpmPhysics() {
        // Verify exact K8 1.6T HEV 6AT ratios (A6MF2H-2)
        double r1 = K8VirtualRpmModel.rpmForSpeedAndGear(20.0, 1);
        ck(Math.abs(r1 - 2648.0) < 15.0, "1st gear @ 20 km/h ~2648 rpm, got " + r1);
        double r3 = K8VirtualRpmModel.rpmForSpeedAndGear(60.0, 3);
        ck(Math.abs(r3 - 3153.0) < 15.0, "3rd gear @ 60 km/h ~3153 rpm, got " + r3);
        double r5 = K8VirtualRpmModel.rpmForSpeedAndGear(100.0, 5);
        ck(Math.abs(r5 - 2854.0) < 15.0, "5th gear @ 100 km/h ~2854 rpm, got " + r5);
        double r6 = K8VirtualRpmModel.rpmForSpeedAndGear(120.0, 6);
        ck(Math.abs(r6 - 2644.0) < 15.0, "6th gear @ 120 km/h ~2644 rpm, got " + r6);

        // Acceleration sweep 0 -> 130 km/h in EV (realRpm=0) under ECO vs SPORT
        K8VirtualRpmModel m = new K8VirtualRpmModel();
        long t = 1_000_000_000L;
        int maxGearSeen = 0;
        for (int step = 0; step <= 130; step++) {
            K8VirtualRpmModel.Result ecoRes = m.update((double) step, 0.0, 35.0, 5, null, false, t);
            if (ecoRes.gear > maxGearSeen) maxGearSeen = ecoRes.gear;
            if (step >= 1) {
                ck(ecoRes.evActive, "EV badge active while realRpm=0 and moving at " + step);
                ck(!ecoRes.displayVirtual, "ECO displays real RPM, not virtual");
                ck(ecoRes.displayRpm != null && ecoRes.displayRpm == 0.0, "ECO displays real 0 RPM in EV");
                ck(ecoRes.virtualRpm != null && ecoRes.virtualRpm >= 780.0 && ecoRes.virtualRpm <= 6500.0,
                        "Virtual RPM always valid in range: " + ecoRes.virtualRpm);
            }
            t += 100_000_000L;
        }
        ck(maxGearSeen == 6, "6-speed upshift reaches 6th gear, max=" + maxGearSeen);

        // Switch to SPORT (or MY DRIVE Engine=SPORT) while driving in EV at 70 km/h
        K8VirtualRpmModel.Result sportRes = m.update(70.0, 0.0, 40.0, 5, null, true, t + 100_000_000L);
        ck(sportRes.displayVirtual, "SPORT displays virtual RPM");
        ck(sportRes.displayRpm != null && sportRes.displayRpm > 1200.0, "SPORT virtual RPM > 1200: " + sportRes.displayRpm);
        ck(sportRes.gear >= 1 && sportRes.gear <= 6, "SPORT gear 1..6: " + sportRes.gear);

        // ICE engine running in ECO -> EV badge off, real RPM shown
        K8VirtualRpmModel.Result iceRes = m.update(70.0, 1950.0, 25.0, 5, null, false, t + 200_000_000L);
        ck(!iceRes.evActive, "EV badge off when ICE running at 1950 rpm");
        ck(!iceRes.displayVirtual, "ECO does not mark virtual");
        ck(iceRes.displayRpm != null && Math.abs(iceRes.displayRpm - 1950.0) < 0.01, "ECO displays real 1950 rpm");
    }

    private static void testCanFdDecodersAndLiveModel() {
        LiveModel model = new LiveModel();
        VerifiedGearConsumer consumer = new VerifiedGearConsumer(model);
        HscanFrameDecoder decoder = new HscanFrameDecoder(true, consumer);

        // Speed 84.5 km/h -> raw10 = 169 = 0x0A9 -> p[6]=0xA9, p[7]=0x00
        int[] clu01 = {VerifiedGearConsumer.FN_CLU_01_1, 0, 0, 0, 0, 0, 0, 0xA9, 0x00};

        // EMS_07_10ms_2: realRpm = 0.0 (EV!) + pedal = 75.5% (raw10 = 772 = 0x304)
        // raw10 = ((p[6]&1)<<9)|((p[5]&255)<<1)|((p[4]&255)>>>7)
        // 0x304 = 0b11_0000_0100 -> bit9=1 (p[6]=1), bits8..1=0b10000010=0x82 (p[5]=0x82), bit0=0 (p[4]=0x00)
        int[] ems07Ev = {VerifiedGearConsumer.FN_EMS_07_2, 0, 0, 0, 0, 0x00, 0x82, 0x01, 0};

        // EMS_08_100ms_1: coolant = 90.0 C -> raw = (90 + 48) / 0.75 = 184 = 0xB8 -> p[1]=0xB8
        int[] ems08 = {VerifiedGearConsumer.FN_EMS_08_1, 0, 0xB8, 0, 0, 0, 0, 0, 0};

        // ESC_01_10ms_3: brake = 24.5 bar -> raw10 = 245 = 0x0F5 -> p[0]=0xF5, p[1]=0x00
        int[] esc01 = {VerifiedGearConsumer.FN_ESC_01_3, 0xF5, 0x00, 0x10, 0, 0, 0, 0, 0};

        // HTCU_04_10ms_1: selector D (5) -> p[5] = 0x50
        int[] htcu04 = {VerifiedGearConsumer.FN_HTCU_04_1, 0, 0, 0, 0, 0, 0x50, 0, 0};

        // SAS_01_10ms_1: steering = -14.6 deg -> signed16 = -146 = 0xFF6E -> p[3]=0x6E, p[4]=0xFF
        int[] sas01 = {VerifiedGearConsumer.FN_SAS_01_1, 0, 0, 0, 0x6E, 0xFF, 0, 0, 0};

        // YRS_01_10ms_2: latG = -0.15, lonG = +0.24
        int latRaw = (int) Math.round((-0.15 + 4.17677312) / 0.000127465);
        int lonRaw = (int) Math.round((0.24 + 4.17677312) / 0.000127465);
        int[] yrs01 = {VerifiedGearConsumer.FN_YRS_01_2, 0, 0, latRaw & 255, (latRaw >>> 8) & 255, lonRaw & 255, (lonRaw >>> 8) & 255, 0, 0};

        byte[] frame = buildCanFdFrame(new int[][]{clu01, ems07Ev, ems08, esc01, htcu04, sas01, yrs01});
        long ts = 5_000_000_000L;
        ck(decoder.feed(frame, 0, frame.length, ts), "CAN-FD frame accepted");
        ck(consumer.matchingFrames == 1, "Matching frame counted");

        // Snapshot in ECO (engineSport = false)
        LiveModel.Snapshot ecoSnap = model.snapshot(ts, false);
        ck(ecoSnap.speed != null && Math.abs(ecoSnap.speed - 84.5) < 0.01, "CAN-FD speed 84.5 km/h");
        ck(ecoSnap.realRpm != null && ecoSnap.realRpm == 0.0, "CAN-FD real RPM 0.0 (EV)");
        ck(ecoSnap.rpm != null && ecoSnap.rpm == 0.0, "ECO displays real RPM 0.0");
        ck(ecoSnap.evActive, "EV badge active in ECO");
        ck(!ecoSnap.rpmVirtual, "ECO not virtual");
        ck(ecoSnap.pedal != null && ecoSnap.pedal > 75.0 && ecoSnap.pedal < 76.0, "10-bit pedal >50% decoded: " + ecoSnap.pedal);
        ck(ecoSnap.coolant != null && Math.abs(ecoSnap.coolant - 90.0) < 0.01, "Coolant 90.0 C");
        ck(ecoSnap.steering != null && Math.abs(ecoSnap.steering - (-14.6)) < 0.05, "Steering -14.6 deg");
        ck(ecoSnap.chassis.brakeBar != null && Math.abs(ecoSnap.chassis.brakeBar - 24.5) < 0.05, "Brake 24.5 bar");
        ck(ecoSnap.chassis.longitudinalG != null && Math.abs(ecoSnap.chassis.longitudinalG - 0.24) < 0.01, "Long G +0.24");
        ck(ecoSnap.chassis.lateralG != null && Math.abs(ecoSnap.chassis.lateralG - (-0.15)) < 0.01, "Lat G -0.15");
        ck(ecoSnap.gear != null && ecoSnap.gear.startsWith("D") && ecoSnap.gear.length() == 2, "6-speed gear D1..D6: " + ecoSnap.gear);

        // Snapshot in SPORT (engineSport = true)
        LiveModel.Snapshot sportSnap = model.snapshot(ts + 50_000_000L, true);
        ck(sportSnap.rpmVirtual, "SPORT uses virtual RPM");
        ck(sportSnap.rpm != null && sportSnap.rpm > 1800.0, "SPORT virtual RPM > 1800 at 84.5 km/h: " + sportSnap.rpm);
    }

    private static void testK8DriveModesAndPayload() {
        ModeLatch latch = new ModeLatch();
        latch.generationLevel(1); // K8 Gen3

        // MY DRIVE (6) with Engine=ECO(4), Suspension=SPORT(5), Steering=NORMAL(2)
        latch.accept(1, 6, 1, 4, 5, 2, 100L);
        ck("MY DRIVE".equals(latch.value(true)), "MY DRIVE label");
        ck("ECO".equals(latch.engineMode(true)), "My Drive engine=ECO");
        ck("SPORT".equals(latch.suspensionMode(true)), "My Drive suspension=SPORT");
        ck("NORMAL".equals(latch.steeringMode(true)), "My Drive steering=NORMAL");
        ck(!latch.engineSport(true), "My Drive engine=ECO -> engineSport false");

        // MY DRIVE (6) with Engine=SPORT(5), Suspension=NORMAL(2), Steering=SPORT(5)
        latch.accept(1, 6, 1, 5, 2, 5, 200L);
        ck("SPORT".equals(latch.engineMode(true)), "My Drive engine=SPORT");
        ck("NORMAL".equals(latch.suspensionMode(true)), "My Drive suspension=NORMAL");
        ck("SPORT".equals(latch.steeringMode(true)), "My Drive steering=SPORT");
        ck(latch.engineSport(true), "My Drive engine=SPORT -> engineSport true");

        // Stock SPORT (3) -> all SPORT
        latch.accept(1, 3, 1, 0, 0, 0, 300L);
        ck("SPORT".equals(latch.value(true)), "Stock SPORT");
        ck("SPORT".equals(latch.engineMode(true)) && "SPORT".equals(latch.suspensionMode(true)) && "SPORT".equals(latch.steeringMode(true)), "Stock SPORT sets all 3");
        ck(latch.engineSport(true), "Stock SPORT -> engineSport true");

        // UiPayload v15 check
        LiveModel m = new LiveModel();
        m.stream(1000L);
        m.canSpeed(60.0, 1000L);
        m.canRpm(0.0, 1000L);
        m.selector(5, 1000L);
        UiPayload.ModeState ms = new UiPayload.ModeState("MY DRIVE", "ECO", "NORMAL", "SPORT", true, 1500, false, 100);
        LiveModel.Snapshot s = m.snapshot(1000L, ms.engineSport());
        String encoded = new UiPayload.Encoder().encode(s, 164.0, ms, 1, 1700000000000L);
        ck(encoded.startsWith("{\"v\":15,"), "UiPayload v15 header");
        ck(encoded.contains("\"MY DRIVE\"") && encoded.contains("\"ECO\"") && encoded.contains("\"NORMAL\"") && encoded.contains("\"SPORT\""),
                "UiPayload contains all K8 modes");
        ck(encoded.contains("\"K8 · 1.6T HYBRID\""), "UiPayload contains HEV vehicle label");
        ck(UiPayload.FIELDS.length == 48, "UiPayload has 48 fields");
    }

    static void testGasoline8AtProfileAndDecoders() {
        // 1. Profile classification: HEV vs Gasoline ICE vs non-K8
        Map<String, String> hevFacts = new HashMap<String, String>(Profile.expected());
        ck(Profile.classify(hevFacts, 19) == Profile.Variant.K8_GL3_HEV, "HEV facts -> K8_GL3_HEV");

        Map<String, String> iceFacts = new HashMap<String, String>();
        iceFacts.put("ro.build.fingerprint", "kia/wp_daudioplus_kia_kr/wp_daudioplus_kia_kr:4.4.2/KVT49L/eng.vmadmin.20260902.181250:user/dev-keys");
        iceFacts.put("ro.product.name", "wp_daudioplus_gl3_kr");
        iceFacts.put("ro.build.version.incremental", "eng.vmadmin.20260902.181250");
        iceFacts.put("ro.build.version.release", "4.4.2");
        iceFacts.put("ro.hardware", "tcc803x");
        iceFacts.put("ro.build.product", "GL3.KOR.0000.V039.001.260902");
        ck(Profile.classify(iceFacts, 19) == Profile.Variant.K8_GL3_ICE, "GL3 V039 ICE -> K8_GL3_ICE");

        Map<String, String> ice22 = new HashMap<String, String>(iceFacts);
        ice22.put("ro.product.name", "wp_daudioplus_gl3_22_kr");
        ice22.put("ro.build.product", "GL3_22.KOR.S5W_M.V038.001.250101");
        ck(Profile.classify(ice22, 19) == Profile.Variant.K8_GL3_ICE, "GL3_22 V038 ICE -> K8_GL3_ICE");

        Map<String, String> igpe = new HashMap<String, String>(iceFacts);
        igpe.put("ro.product.name", "wp_daudioplus_igpe_kr");
        igpe.put("ro.build.product", "IGPE21.KOR.S5W_M.V039.001.260902");
        ck(Profile.classify(igpe, 19) == Profile.Variant.NONE, "Grandeur IGPE rejected");

        Map<String, String> evCar = new HashMap<String, String>(iceFacts);
        evCar.put("ro.product.name", "wp_daudioplus_gl3ev_kr");
        ck(Profile.classify(evCar, 19) == Profile.Variant.NONE, "EV product rejected");
        ck(Profile.classify(iceFacts, 21) == Profile.Variant.NONE, "Non-API19 rejected");

        // 2. CanProfile dual check
        Map<String, Object> iceConf = new HashMap<String, Object>();
        Map<String, Object> gen = new HashMap<String, Object>();
        gen.put("status", "derived"); gen.put("value", Integer.valueOf(1));
        iceConf.put("derived_gen3can", gen);
        Map<String, Object> feats = new HashMap<String, Object>();
        String[][] fspec = {
                {"com.hkmc.software.vcrm", "true"},
                {"com.hkmc.hardware.hev", "false"},
                {"com.hkmc.hardware.phev", "false"},
                {"com.hkmc.hardware.ev", "false"},
                {"com.hkmc.hardware.ev2", "false"},
                {"com.hkmc.software.can_support.only_support_mm_can", "false"}
        };
        for (String[] row : fspec) {
            Map<String, Object> entry = new HashMap<String, Object>();
            entry.put("ok", Boolean.TRUE);
            entry.put("value", Boolean.valueOf(row[1]));
            feats.put(row[0], entry);
        }
        iceConf.put("oem_features", feats);
        ck(CanProfile.matches(null, iceConf, Profile.Variant.K8_GL3_ICE), "ICE CanProfile matches when hev=false");
        ck(!CanProfile.matches(null, iceConf, Profile.Variant.K8_GL3_HEV), "HEV CanProfile rejects when hev=false");

        // 3. K8GasolineGearModel across all 8 gears for BOTH 3.510 (3.5 FWD) and 3.648 (2.5 / 3.5 AWD) final drives
        double[] testSpeeds = {18.0, 32.0, 50.0, 68.0, 82.0, 96.0, 112.0, 130.0};
        for (double finalDrive : new double[]{3.510, 3.648}) {
            K8GasolineGearModel gm = new K8GasolineGearModel();
            long t = 1_000_000_000L;
            for (int g = 1; g <= 8; g++) {
                double spd = testSpeeds[g - 1];
                double wheelRpm = (spd / 3.6) / K8GasolineGearModel.TIRE_CIRCUMFERENCE_M * 60.0;
                double realRpm = wheelRpm * K8GasolineGearModel.GEAR_RATIOS[g - 1] * finalDrive;
                t += 500_000_000L;
                K8GasolineGearModel.Result res = gm.update(spd, realRpm, 5, null, t);
                ck(res.gear == g, "8AT gear " + g + " at FD=" + finalDrive + " got " + res.gear);
                ck(res.displayRpm != null && Math.abs(res.displayRpm - realRpm) < 0.01, "ICE always displays real RPM");
            }
            K8GasolineGearModel.Result creep = gm.update(2.0, 750.0, 5, null, t + 500_000_000L);
            ck(creep.gear == 1, "8AT creep stays gear 1");
            K8GasolineGearModel.Result park = gm.update(0.0, 720.0, 0, null, t + 1_000_000_000L);
            ck(park.gear == 0, "8AT Park gear 0");
        }

        // 4. VerifiedGearConsumer ICE Gen3 CAN-FD decoding + collision isolation
        LiveModel iceModel = new LiveModel();
        iceModel.setIceMode(true);
        VerifiedGearConsumer iceConsumer = new VerifiedGearConsumer(iceModel, true);
        HscanFrameDecoder dec = new HscanFrameDecoder(true, iceConsumer);

        int[] cluIce = {VerifiedGearConsumer.ICE_FN_CLU_01_1, 0, 0, 0, 0, 0, 0, 0xDC, 0x00};
        int[] ems01 = {VerifiedGearConsumer.ICE_FN_EMS_01_3, 0, 0, 0, 0, 0, 0, 0x90, 0x1F};
        int[] ems02_1 = {VerifiedGearConsumer.ICE_FN_EMS_02_1, 0, 0, 0, 0, 0, 0xB8, 0, 0};
        int[] ems02_2 = {VerifiedGearConsumer.ICE_FN_EMS_02_2, 0, 0, 0, 0x66, 0x01, 0, 0, 0};
        int[] tcu01 = {VerifiedGearConsumer.ICE_FN_TCU_01_1, 0, 0, 0, 0, 0x05, 0, 0, 0};
        int[] escIce = {VerifiedGearConsumer.ICE_FN_ESC_01_3, 0xDC, 0x05, 0, 0, 0, 0, 0, 0};
        int[] sasIce = {VerifiedGearConsumer.ICE_FN_SAS_01_1, 0, 0, 0, 0x7D, 0x00, 0, 0, 0};
        int[] decoyHevSpeed = {VerifiedGearConsumer.FN_CLU_01_1, 0, 0, 0, 0, 0, 0, 0x04, 0x00};
        int[] decoyHevSel = {VerifiedGearConsumer.FN_HTCU_04_1, 0, 0, 0, 0, 0, 0x70, 0, 0};

        byte[] iceFrame = buildCanFdFrame(new int[][]{cluIce, ems01, ems02_1, ems02_2, tcu01, escIce, sasIce, decoyHevSpeed, decoyHevSel});
        long ts = 2_000_000_000L;
        ck(dec.feed(iceFrame, 0, iceFrame.length, ts), "ICE CAN-FD frame decoded");
        LiveModel.Snapshot iceSport = iceModel.snapshot(ts, true);
        ck(iceSport.iceMode, "Snapshot marks iceMode=true");
        ck(LiveModel.LABEL_ICE.equals(iceSport.vehicleLabel), "Vehicle label is K8 · GASOLINE 8AT");
        ck(iceSport.speed != null && Math.abs(iceSport.speed - 110.0) < 0.01, "ICE speed 110.0 (decoy 0x0044 ignored)");
        ck(iceSport.rpm != null && Math.abs(iceSport.rpm - 2020.0) < 0.01, "ICE SPORT uses real RPM 2020.0 directly");
        ck(!iceSport.evActive && !iceSport.rpmVirtual, "ICE never sets evActive or rpmVirtual");
        ck("D8".equals(iceSport.gear), "ICE infers 8th gear D8 (decoy 0x00c4 R ignored), got " + iceSport.gear);
        ck(iceSport.coolant != null && Math.abs(iceSport.coolant - 90.0) < 0.05, "ICE coolant 90.0C");
        ck(iceSport.pedal != null && Math.abs(iceSport.pedal - 35.0) < 0.5, "ICE pedal ~35%");
        ck(iceSport.chassis.brakeBar != null && Math.abs(iceSport.chassis.brakeBar - 150.0) < 0.05, "12-bit brake 150.0 bar");
        ck(iceSport.steering != null && Math.abs(iceSport.steering - 12.5) < 0.05, "ICE steering +12.5 deg");

        UiPayload.Encoder encIce = new UiPayload.Encoder();
        String iceJson = encIce.encode(iceSport, 164.0,
                new UiPayload.ModeState("SPORT", "SPORT", "SPORT", "SPORT", true, 1000L, false, 2000L), 2, 2000L);
        ck(iceJson.startsWith("{\"v\":15,") && iceJson.contains("\"K8 · GASOLINE 8AT\"") && iceJson.contains("\"D8\""),
                "UiPayload v15 encodes ICE K8 · GASOLINE 8AT and D8");
    }

    public static void main(String[] args) {
        testIdentityAndManifest();
        testVirtualRpmPhysics();
        testCanFdDecodersAndLiveModel();
        testK8DriveModesAndPayload();
        testGasoline8AtProfileAndDecoders();
        System.out.println("PASS K8HevPortTest checks=" + checks);
    }
}
