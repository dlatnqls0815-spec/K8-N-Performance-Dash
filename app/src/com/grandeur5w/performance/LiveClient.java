package com.grandeur5w.performance;

import android.content.Context;
import android.os.Binder;
import android.os.SystemClock;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** K8 GL3HEV visible-screen reader (read-only CAN-FD + Binder getters). */
final class LiveClient implements Runnable, BinderAccess.Sink {
    /** Confirmed on K8 GL3HEV: BCM.getSpeed_KMHUnit() returns 0.5 km/h steps (65 = 32.5 km/h). */
    static final double K8_BCM_SPEED_DIVISOR = 2.0;

    private static final AtomicBoolean LEASE = new AtomicBoolean(), EXPORT_LEASE = new AtomicBoolean();
    private static final Object START_GATE = new Object();
    final LiveModel model = new LiveModel();
    final ModeLatch modeLatch = new ModeLatch();
    private final InitialDisplayMode initialDisplay = new InitialDisplayMode();
    private long seenModeRevision = -1;
    private boolean hadLiveModeFeed;
    private volatile Double brakeReferenceBar = PressureRatio.DEFAULT_REFERENCE_BAR;
    private volatile boolean throttleProfileReady;
    private final Context context;
    private final AtomicBoolean active = new AtomicBoolean(true), datcActive = new AtomicBoolean();
    private final ArrayBlockingQueue<Temperature> temperatures = new ArrayBlockingQueue<Temperature>(64);
    private SharedCanStream.Subscription can;
    private final Object canGate = new Object();
    private final ArrayBlockingQueue<HscanFrameDecoder.Frame> frames = new ArrayBlockingQueue<HscanFrameDecoder.Frame>(256);
    private boolean canConnected;
    private long frameCount;
    private LiveLog log;
    private BinderAccess.Endpoint bcm, hscan, datc, usm, system;
    private int directGeneration = 1;
    private Binder datcListener, cookie;
    private boolean datcAttempted;
    private volatile boolean datcTrusted;
    private long lastDiagnosticNs;
    private int samples;
    private final java.util.concurrent.atomic.AtomicInteger callbackDrops = new java.util.concurrent.atomic.AtomicInteger();
    private String lastGear = "";

    private static final class Temperature {
        final float c; final int state; final long arrival;
        Temperature(float c, int s, long t) { this.c = c; state = s; arrival = t; }
    }

    LiveClient(Context c) { context = c.getApplicationContext(); }
    void setBrakeReference(Double value) { brakeReferenceBar = PressureRatio.validReference(value) ? value : null; }
    static boolean workerActive() { return LEASE.get() || EXPORT_LEASE.get(); }
    static boolean beginExport() { synchronized (START_GATE) { if (workerActive()) return false; EXPORT_LEASE.set(true); return true; } }
    static void endExport() { EXPORT_LEASE.set(false); }

    boolean start() {
        synchronized (START_GATE) { if (!active.get() || EXPORT_LEASE.get() || !LEASE.compareAndSet(false, true)) return false; }
        try { new Thread(this, "k8-performance-reader").start(); return true; }
        catch (RuntimeException e) { LEASE.set(false); throw e; }
        catch (Error e) { LEASE.set(false); throw e; }
    }

    void stop() {
        synchronized (canGate) { throttleProfileReady = false; active.set(false); ThrottleTrace.stop(this, "reader_stopped"); }
        modeLatch.clear(); datcActive.set(false); model.stop();
    }

    boolean throttleReady() { synchronized (canGate) { return active.get() && throttleProfileReady && canConnected; } }
    boolean startThrottleTrace() { synchronized (canGate) { return throttleReady() && ThrottleTrace.start(context, this); } }
    private static JSONObject obj() { return new JSONObject(); }
    private static void put(JSONObject j, String k, Object v) { try { j.put(k, v == null ? JSONObject.NULL : v); } catch (Exception ignored) { } }
    private void record(String type, JSONObject data) {
        DiagRing.shared().add(LogSaver.stamp() + " " + type + " " + (data == null ? "{}" : data.toString()));
        if (log != null) log.event(type, data);
    }
    private String lastModeKey = "", lastFeedKey = "";

    public void event(String type, JSONObject data) {
        if ("endpoint_dead".equals(type) || "binder_died".equals(type)) { stop(); return; }
        if ("datc_callback_rejected".equals(type)) datcTrusted = false;
    }

    public void datc(float[] values, int[] states, long at) {
        if (datcActive.get() && !temperatures.offer(new Temperature(values[4], states[4], at))) {
            callbackDrops.incrementAndGet();
            datcTrusted = false;
        }
    }

    private BinderAccess.Endpoint lookup(String service, String descriptor) {
        if (!active.get()) return null;
        BinderAccess.Endpoint e = BinderAccess.connect(service, descriptor, this);
        record("endpoint", e.asJson());
        return e;
    }

    private JSONObject read(BinderAccess.Endpoint e, int code, boolean floating) {
        if (!active.get()) { JSONObject j = obj(); put(j, "ok", false); return j; }
        return BinderAccess.read(e, code, floating);
    }

    private static boolean ok(JSONObject r) { return r != null && r.optBoolean("ok") && r.optLong("call_end_ns") - r.optLong("call_start_ns") < LiveModel.DYNAMIC_TTL_NS; }
    private static Double number(JSONObject r) { Object x = r == null ? null : r.opt("value"); return ok(r) && x instanceof Number ? ((Number) x).doubleValue() : null; }
    private static boolean trueRead(JSONObject r) { return ok(r) && Boolean.TRUE.equals(r.opt("value")); }

    private void registerTemperature() {
        if (datc == null || datc.binder == null || !active.get()) return;
        JSONObject before = read(datc, 12, false);
        if (!trueRead(before)) { record("temperature_registration_skipped", before); return; }
        datcListener = BinderAccess.datcCallback(this, datcActive);
        cookie = new Binder();
        datcActive.set(true);
        datcAttempted = true;
        JSONObject registration = BinderAccess.cacheSubscription(datc, 1, datcListener, cookie);
        JSONObject after = read(datc, 12, false);
        datcTrusted = registration.optBoolean("ok") && trueRead(after) && active.get();
        JSONObject info = obj();
        put(info, "registration", registration); put(info, "ready_before", before); put(info, "ready_after", after); put(info, "trusted", datcTrusted);
        record("temperature_registration", info);
        if (!datcTrusted) removeTemperature();
    }

    private void removeTemperature() {
        datcActive.set(false); datcTrusted = false;
        model.temperatureReady(false, SystemClock.elapsedRealtimeNanos());
        temperatures.clear();
        if (datcAttempted && datc != null && datc.binder != null) {
            JSONObject r = BinderAccess.cacheSubscription(datc, 2, datcListener, cookie);
            record("temperature_removed", r);
            if (r.optBoolean("ok")) datcAttempted = false;
        }
    }

    private void drain(VerifiedGearConsumer gear) {
        for (int i = 0; i < 64 && active.get(); i++) {
            Temperature t = temperatures.poll();
            if (t == null) break;
            if (datcTrusted) model.temperature(t.c, t.state, t.arrival);
        }
        if (gear != null) {
            for (int i = 0; i < 256 && active.get(); i++) {
                synchronized (canGate) {
                    if (!canConnected) { frames.clear(); break; }
                    HscanFrameDecoder.Frame f = frames.poll();
                    if (f == null) break;
                    gear.onFrame(f);
                    frameCount++;
                }
            }
        }
    }

    private void pollDirectDriveMode(long at) {
        if (system == null || system.binder == null || !active.get()) return;
        AutoModeFeed.Observation obs = AutoModeFeed.read(at);
        String feedKey = "healthy=" + obs.healthy + " valid=" + obs.valid + " raw=" + obs.raw + " gen=" + obs.generation
                + " fb(eng/susp/steer)=" + obs.fbEngine + "/" + obs.fbSuspension + "/" + obs.fbSteering;
        if (!feedKey.equals(lastFeedKey)) {
            lastFeedKey = feedKey;
            JSONObject info = obj();
            put(info, "feed", feedKey);
            put(info, "label", ModeLatch.mapDriveMode(obs.raw, 1));
            record("drive_mode_feed", info);
        }
        if (obs.healthy && obs.at >= 0) return; // AutoSportMonitor already owns live mode feed.
        InitialModeCache.Result cached = InitialModeCache.read(system.binder);
        String key = cached.ok ? (cached.data == null ? "null" : cached.data.json(directGeneration).toString()) : "error " + cached.diagnostic.optString("error");
        if (!key.equals(lastModeKey)) {
            lastModeKey = key;
            JSONObject info = obj();
            put(info, "generation_tx34", directGeneration);
            put(info, "cache", cached.diagnostic);
            record("drive_mode_raw", info);
        }
        if (cached.ok && cached.data != null) {
            DriveModeData d = cached.data;
            int fbEng = d.arrays != null && d.arrays.length > 1 && d.arrays[1] != null && d.arrays[1].length >= 3 ? (d.arrays[1][0] & 255) : -1;
            int fbSusp = d.arrays != null && d.arrays.length > 1 && d.arrays[1] != null && d.arrays[1].length >= 3 ? (d.arrays[1][1] & 255) : -1;
            int fbSteer = d.arrays != null && d.arrays.length > 1 && d.arrays[1] != null && d.arrays[1].length >= 3 ? (d.arrays[1][2] & 255) : -1;
            int valid = (d.valid != 0 && d.current != 15) ? 1 : 0;
            AutoModeFeed.mode(valid, d.current, directGeneration, fbEng, fbSusp, fbSteer, cached.end, false);
        }
    }

    public void run() {
        VerifiedGearConsumer gear = null;
        try {
            log = new LiveLog(context);
            Profile profile = new Profile();
            JSONObject framework = profile.verifyFramework();
            JSONObject start = obj();
            put(start, "version", BuildInfo.VERSION);
            put(start, "uid", android.os.Process.myUid());
            put(start, "package", context.getPackageName());
            put(start, "build_matches", profile.matches);
            put(start, "k8_variant", profile.variant.name());
            put(start, "framework", framework);
            record("start", start);
            if (!profile.matches || !framework.optBoolean("ok")) {
                model.phase("현재 차량 소프트웨어 확인 필요");
                return;
            }
            model.setIceMode(profile.isGasoline());
            if (!active.get()) return;
            Map<String, Object> config = OemFeatureReadPlan.read(true);
            boolean gearAllowed = CanProfile.matches(context, config, profile.variant);
            JSONObject observed = new JSONObject(config);
            put(observed, "verified_gear_profile", gearAllowed);
            put(observed, "k8_variant", profile.variant.name());
            record("configuration", observed);

            bcm = lookup(ReadContract.BCM_SERVICE, ReadContract.BCM_DESCRIPTOR);
            hscan = lookup(ReadContract.HSCAN_SERVICE, ReadContract.HSCAN_DESCRIPTOR);
            datc = lookup(ReadContract.DATC_SERVICE, ReadContract.DATC_DESCRIPTOR);
            usm = lookup(ReadContract.USM_SERVICE, ReadContract.USM_DESCRIPTOR);
            system = lookup(ReadContract.SYSTEM_SERVICE, ReadContract.SYSTEM_DESCRIPTOR);
            if (system != null && system.binder != null) {
                JSONObject gen = read(system, 34, false);
                Double gv = number(gen);
                if (gv != null && gv.intValue() >= 0) directGeneration = gv.intValue();
            }

            registerTemperature();
            if (!active.get()) return;
            if (gearAllowed) {
                gear = new VerifiedGearConsumer(model, profile.isGasoline(), RawCanCatalog.shared());
                throttleProfileReady = true;
                can = SharedCanStream.subscribe("dashboard", new SharedCanStream.Sink() {
                    public void frame(long connection, HscanFrameDecoder.Frame f) {
                        synchronized (canGate) {
                            if (!active.get()) return;
                            ThrottleTrace.frame(LiveClient.this, connection, f);
                            canConnected = true;
                            if (!frames.offer(f)) {
                                callbackDrops.incrementAndGet();
                                canConnected = false;
                                frames.clear();
                                active.set(false);
                                ThrottleTrace.stop(LiveClient.this, "dashboard_queue_overflow");
                                model.stop();
                            }
                        }
                    }
                    public void lost(long connection, String why) {
                        synchronized (canGate) {
                            ThrottleTrace.stop(LiveClient.this, "stream_lost");
                            canConnected = false;
                            frames.clear();
                            model.streamClosed();
                        }
                    }
                });
            } else {
                model.phase("K8 CAN-FD 구성 확인 필요");
            }

            long lastAuxiliaryNs = -1, lastTireUnitNs = -1, lastModePollNs = -1;
            JSONObject rpm = null, ready = null, unit = null, tireUnit = null;
            boolean referenceLogged = false;
            Double lastReference = null;
            while (active.get()) {
                long at = SystemClock.elapsedRealtimeNanos();
                Double reference = brakeReferenceBar;
                if (!referenceLogged || !(lastReference == null ? reference == null : lastReference.equals(reference))) {
                    JSONObject info = obj();
                    put(info, "brakeReferenceBar", reference);
                    record("brake_reference_changed", info);
                    referenceLogged = true;
                    lastReference = reference;
                }
                if (lastTireUnitNs < 0 || at - lastTireUnitNs >= 1000000000L) {
                    tireUnit = read(usm, 494, false);
                    Double value = number(tireUnit);
                    model.tireUnit(value != null && value == Math.rint(value) ? value.intValue() : -1, SystemClock.elapsedRealtimeNanos());
                    lastTireUnitNs = at;
                }
                if (lastModePollNs < 0 || at - lastModePollNs >= 250000000L) {
                    pollDirectDriveMode(at);
                    lastModePollNs = at;
                }
                drain(gear);

                JSONObject unitBefore = read(bcm, 46, false);
                JSONObject speed = read(bcm, 47, true);
                JSONObject unitAfter = read(bcm, 46, false);
                Double u1 = number(unitBefore), u2 = number(unitAfter);
                boolean unitGood = u1 != null && u1.equals(u2) && (u1 == 0 || u1 == 1);
                Double rawSpeed = unitGood ? number(speed) : null;
                Double kph = rawSpeed == null ? null : Double.valueOf(rawSpeed.doubleValue() / K8_BCM_SPEED_DIVISOR);
                model.speed(kph, SystemClock.elapsedRealtimeNanos());

                if (lastAuxiliaryNs < 0 || at - lastAuxiliaryNs >= 100000000L) {
                    rpm = active.get() ? BinderAccess.rpmRead(hscan) : null;
                    model.rpm(number(rpm), SystemClock.elapsedRealtimeNanos());
                    JSONObject gearPos = read(hscan, 120, false);
                    Double gp = number(gearPos);
                    if (gp != null) model.binderSelector(gp.intValue(), SystemClock.elapsedRealtimeNanos());
                    ready = read(datc, 12, false);
                    unit = read(datc, 3, false);
                    Double unitValue = number(unit);
                    boolean validReady = datcTrusted && trueRead(ready) && unitValue != null && unitValue == 1;
                    model.temperatureReady(validReady, SystemClock.elapsedRealtimeNanos());
                    if (datcAttempted && !trueRead(ready)) removeTemperature();
                    lastAuxiliaryNs = at;
                }

                drain(gear);
                samples++;
                UiPayload.ModeState modeState = uiMode();
                LiveModel.Snapshot snapshot = model.snapshot(SystemClock.elapsedRealtimeNanos(), modeState.engineSport());
                String label = snapshot.gear == null ? "" : snapshot.gear;
                if (at - lastDiagnosticNs >= 1000000000L || !label.equals(lastGear)) {
                    JSONObject info = displayLive(snapshot, reference);
                    put(info, "samples", samples);
                    put(info, "speed_read", speed);
                    put(info, "rpm_read", rpm);
                    put(info, "temperature_ready", ready);
                    put(info, "temperature_unit", unit);
                    put(info, "tire_unit_read", tireUnit);
                    record("sample", info);
                    lastDiagnosticNs = at;
                    lastGear = label;
                }
                long pause = 50 - (SystemClock.elapsedRealtimeNanos() - at) / 1000000L;
                if (pause > 0) Thread.sleep(pause);
            }
        } catch (Throwable e) {
            JSONObject error = obj();
            put(error, "class", e.getClass().getName());
            record("error", error);
            model.phase("차량 연결 확인 필요");
        } finally {
            try {
                synchronized (canGate) { throttleProfileReady = false; active.set(false); ThrottleTrace.stop(this, "reader_closed"); }
                datcActive.set(false);
                if (can != null) { can.close(); record("shared_socket_end", SharedCanStream.stats()); }
                removeTemperature();
                if (bcm != null) bcm.close();
                if (hscan != null) hscan.close();
                if (datc != null) datc.close();
                if (usm != null) usm.close();
                if (system != null) system.close();
                modeLatch.clear();
                model.streamClosed();
                if (gear != null) {
                    JSONObject p = obj();
                    put(p, "shared_reader", true);
                    put(p, "frames_delivered_to_dashboard", frameCount);
                    put(p, "selector_records", gear.selectorRecords);
                    put(p, "can_speed_records", gear.canSpeedRecords);
                    put(p, "can_rpm_records", gear.canRpmRecords);
                    put(p, "thermal_records", gear.thermalRecords);
                    put(p, "pedal_records", gear.pedalRecords);
                    put(p, "steering_records", gear.steeringRecords);
                    put(p, "esp12_records", gear.esp12Records);
                    put(p, "tpms_records", gear.tpmsRecords);
                    put(p, "callback_drops", callbackDrops.get());
                    record("end", p);
                }
            } finally {
                try { if (log != null) log.close(); } finally { LEASE.set(false); }
            }
        }
    }

    synchronized AutoModeFeed.Observation modeObservation() {
        AutoModeFeed.Observation feed = AutoModeFeed.read(SystemClock.elapsedRealtimeNanos());
        boolean live = active.get() && feed.healthy;
        if (live) {
            modeLatch.generationLevel(feed.generation);
            if (feed.revision > seenModeRevision) {
                modeLatch.accept(feed.valid, feed.raw, feed.generation,
                        feed.fbEngine, feed.fbSuspension, feed.fbSteering, feed.at);
                seenModeRevision = feed.revision;
            }
            hadLiveModeFeed = true;
        } else {
            modeLatch.clear();
            if (hadLiveModeFeed) seenModeRevision = Math.max(seenModeRevision, feed.revision);
        }
        return feed;
    }

    synchronized JSONObject uiPayload(LiveModel.Snapshot s, Double reference, int epoch, long wall) {
        UiPayload.ModeState mode = uiMode();
        JSONObject packet = UiPayload.pack(s, reference, mode, epoch, wall);
        put(packet, "b", mode.initial);
        put(packet, "m", mode.eventMs);
        return packet;
    }

    synchronized UiPayload.ModeState uiMode() {
        AutoModeFeed.Observation feed = modeObservation();
        boolean live = active.get() && feed.healthy;
        return new UiPayload.ModeState(
                modeLatch.value(live),
                modeLatch.engineMode(live),
                modeLatch.steeringMode(live),
                modeLatch.suspensionMode(live),
                live,
                feed.remainingHealthMs,
                initialDisplay.observe(live, feed.at),
                !live || feed.initial || feed.at < 0 ? -1 : feed.at / 1000000L);
    }

    synchronized JSONObject displayLive(LiveModel.Snapshot s, Double reference) {
        UiPayload.ModeState mode = uiMode();
        JSONObject j = display(s, reference);
        put(j, "driveModeInitialDefault", mode.initial);
        put(j, "driveModeLive", mode.live);
        put(j, "driveMode", mode.mode);
        put(j, "engineMode", mode.engineMode);
        put(j, "steeringMode", mode.steeringMode);
        put(j, "suspensionMode", mode.suspensionMode);
        put(j, "driveModeSource", mode.live ? "k8_system_individual_drive_mode" : "unknown");
        return j;
    }

    static JSONObject display(LiveModel.Snapshot s) { return display(s, PressureRatio.DEFAULT_REFERENCE_BAR); }

    static JSONObject display(LiveModel.Snapshot s, Double reference) {
        JSONObject j = obj();
        put(j, "source", "v039");
        put(j, "speed", s.speed);
        put(j, "rpm", s.rpm);
        put(j, "realRpm", s.realRpm);
        put(j, "virtualRpm", s.virtualRpm);
        put(j, "evActive", s.evActive);
        put(j, "rpmVirtual", s.rpmVirtual);
        put(j, "vehicleLabel", s.vehicleLabel);
        put(j, "outside", s.outside);
        put(j, "transmission", s.transmission);
        put(j, "coolant", s.coolant);
        put(j, "engineOil", s.engineOil);
        put(j, "voltage", s.voltage);
        put(j, "pedal", s.pedal);
        put(j, "steering", s.steering);
        put(j, "longitudinalG", s.chassis.longitudinalG);
        put(j, "lateralG", s.chassis.lateralG);
        put(j, "brakePressureBar", s.chassis.brakeBar);
        put(j, "gear", s.gear);
        put(j, "gearMode", s.gearMode);
        put(j, "status", s.status);
        put(j, "complete", s.complete);
        put(j, "streamLive", s.streamLive);
        put(j, "pressureFL", s.pressures[0]); put(j, "pressureFR", s.pressures[1]);
        put(j, "pressureRL", s.pressures[2]); put(j, "pressureRR", s.pressures[3]);
        put(j, "pressureRaw", s.pressureRaw[0] + "," + s.pressureRaw[1] + "," + s.pressureRaw[2] + "," + s.pressureRaw[3]);
        put(j, "pressureStatus", s.pressureStatus);
        put(j, "pressureAgeMs", s.pressureAgeMs);
        put(j, "tireUnitRaw", s.tireUnit);
        put(j, "thermalRaw", s.thermalRaw[0] + "," + s.thermalRaw[1] + "," + s.thermalRaw[2]);
        put(j, "gearCalc", s.calculatedGear);
        return j;
    }
}
