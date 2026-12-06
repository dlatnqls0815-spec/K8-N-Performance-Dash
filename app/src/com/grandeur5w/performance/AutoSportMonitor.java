package com.grandeur5w.performance;

import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/**
 * K8 GL3HEV DriveMode authority via ISystemService (INModeListener callback + getIndividualDriveMode tx 49)
 * plus reverse status via ISystemListener callback 8.
 */
final class AutoSportMonitor implements Runnable {
    interface Host {
        boolean enabled();
        boolean screenOn();
        boolean shouldRun();
        void status(String text);
        void launch(AutoSportMonitor owner, AutoSportPolicy policy, long ticket);
    }

    private static final AtomicBoolean LEASE = new AtomicBoolean();
    final AutoSportPolicy policy = new AutoSportPolicy();
    private final WakeModeWindow wake = new WakeModeWindow();
    private final Context context;
    private final Host host;
    private final Object callbackGate = new Object();
    private final AtomicBoolean active = new AtomicBoolean(true);
    private volatile boolean broken;
    private final java.util.concurrent.atomic.AtomicLong session = new java.util.concurrent.atomic.AtomicLong();
    private int candbGeneration = 1;
    private int lastModeRaw = -1;
    private boolean modeResync = true;
    private long lastModeAtNs = -1L;
    private volatile DriveModeCapture capture;
    private volatile AutoSystemWatch reverse;
    private BinderAccess.Endpoint endpoint;
    private static final class ReverseEvent {
        final boolean value; final long at;
        ReverseEvent(boolean v, long t) { value = v; at = t; }
    }
    private final java.util.concurrent.ArrayBlockingQueue<ReverseEvent> reversals =
            new java.util.concurrent.ArrayBlockingQueue<ReverseEvent>(32);
    private volatile boolean registered;
    private volatile long lastStep;
    private volatile boolean terminal;
    private String previousStatus = "";

    AutoSportMonitor(Context c, Host h) { context = c.getApplicationContext(); host = h; }

    boolean start() {
        if (!active.get() || !LEASE.compareAndSet(false, true)) return false;
        try {
            new Thread(this, "k8-sport-monitor").start();
            return true;
        } catch (RuntimeException e) { LEASE.set(false); throw e; }
          catch (Error e) { LEASE.set(false); throw e; }
    }

    boolean terminal() { return terminal; }
    static boolean workerActive() { return LEASE.get(); }

    void display(boolean on) {
        synchronized (callbackGate) {
            if (!on) {
                wake.off(); modeResync = true; lastModeAtNs = -1L;
                policy.lost(); AutoModeFeed.clear(); reversals.clear();
            } else if (!wake.on(SystemClock.elapsedRealtimeNanos())) {
                modeResync = true; lastModeAtNs = -1L;
                policy.lost(); AutoModeFeed.clear();
            }
            log("display_listener_retained", ModeTrace.info("screen_on", on, "registered", registered));
        }
    }

    void cancelPending() { policy.enabled(false); }
    void stop() { active.set(false); invalidate(); }

    private void invalidate() {
        synchronized (callbackGate) {
            broken = true; modeResync = true; lastModeAtNs = -1L; wake.clear();
            session.incrementAndGet(); policy.lost(); AutoModeFeed.clear();
            DriveModeCapture c = capture; if (c != null) c.requestClose();
            AutoSystemWatch r = reverse; if (r != null) r.requestClose();
        }
    }

    void checkHealth(long ignored) {
        synchronized (callbackGate) {
            long now = SystemClock.elapsedRealtimeNanos();
            if (host.screenOn() && lastStep != 0 && now >= lastStep
                    && now - lastStep > 2000000000L && !wake.fresh(now)) {
                invalidate();
            }
        }
    }

    private boolean running() { return active.get() && host.shouldRun(); }
    private boolean current(long epoch) { return running() && !broken && session.get() == epoch; }

    private static JSONObject info(String key, Object value) {
        JSONObject j = new JSONObject();
        try { j.put(key, value); } catch (Exception ignored) { }
        return j;
    }

    private boolean modeFresh(long now) {
        return lastModeAtNs >= 0 && now >= lastModeAtNs && now - lastModeAtNs < GatewayModeGate.TTL_NS;
    }

    private void dispatchReady(long epoch) {
        long ticket;
        synchronized (callbackGate) {
            long now = SystemClock.elapsedRealtimeNanos();
            if (!host.screenOn() || !registered || !current(epoch) || !modeFresh(now)) return;
            ticket = policy.reserve(now);
        }
        if (ticket != 0) {
            host.launch(this, policy, ticket);
        }
    }

    boolean approve(long ticket, long now) {
        synchronized (callbackGate) {
            if (!running() || broken || !modeFresh(now)) {
                policy.release(ticket);
                return false;
            }
            return policy.approve(ticket, now);
        }
    }

    private void applyDriveMode(long epoch, DriveModeData data, long at, boolean fromCache) {
        if (data == null) return;
        int fbEng = data.arrays != null && data.arrays.length > 1 && data.arrays[1] != null && data.arrays[1].length >= 3
                ? (data.arrays[1][0] & 255) : -1;
        int fbSusp = data.arrays != null && data.arrays.length > 1 && data.arrays[1] != null && data.arrays[1].length >= 3
                ? (data.arrays[1][1] & 255) : -1;
        int fbSteer = data.arrays != null && data.arrays.length > 1 && data.arrays[1] != null && data.arrays[1].length >= 3
                ? (data.arrays[1][2] & 255) : -1;
        synchronized (callbackGate) {
            if (!current(epoch)) return;
            boolean valid = data.valid != 0 && data.current != 15;
            if (valid) wake.callback(at); else wake.clear();
            boolean suppressAuto = fromCache || (modeResync && valid && lastModeRaw == data.current);
            policy.generation(candbGeneration);
            policy.enabled(host.enabled() && host.screenOn());
            AutoModeFeed.contact(at);
            policy.contact(at);
            AutoModeFeed.mode(valid ? 1 : 0, data.current, candbGeneration, fbEng, fbSusp, fbSteer, at, fromCache);
            policy.mode(valid ? 1 : 0, data.current, at, suppressAuto);
            lastModeAtNs = at;
            if (valid) { lastModeRaw = data.current; modeResync = false; }
        }
        dispatchReady(epoch);
    }

    private void log(String type, JSONObject value) { AutoSportLog.event(context, type, value); }

    private void state(String text) {
        host.status(text);
        if (!text.equals(previousStatus)) {
            previousStatus = text;
            log("monitor_state", info("status", text));
        }
    }

    private AutoSystemWatch reverseWatch(final long epoch) {
        return new AutoSystemWatch(endpoint.binder, new AutoSystemWatch.Sink() {
            public void reverse(boolean value, long at) {
                synchronized (callbackGate) {
                    if (current(epoch)) {
                        policy.reverse(value, at);
                        if (!reversals.offer(new ReverseEvent(value, at))) invalidate();
                    }
                }
                dispatchReady(epoch);
            }
            public void rejected() { if (current(epoch)) invalidate(); }
        });
    }

    private void disconnect() {
        invalidate();
        AutoSystemWatch r = reverse; reverse = null; if (r != null) r.close();
        DriveModeCapture c = capture; capture = null; if (c != null) c.close();
        if (endpoint != null) { endpoint.close(); endpoint = null; }
    }

    public void run() {
        try {
            Profile profile = new Profile();
            JSONObject verified = profile.verifyFramework();
            log("profile", verified);
            if (!profile.matches || !verified.optBoolean("ok")) {
                terminal = true;
                state("차량 소프트웨어 확인 필요");
                return;
            }
            boolean configured = false;
            while (running()) {
                if (!configured) {
                    configured = CanProfile.matches(context, OemFeatureReadPlan.read(true), profile.variant);
                    if (!configured) {
                        state("차량 CAN 구성 확인 중");
                        Thread.sleep(1000);
                        continue;
                    }
                }
                lastStep = 0; reversals.clear(); broken = false;
                final long epoch = session.incrementAndGet();
                policy.lost(); policy.enabled(host.enabled()); AutoModeFeed.clear(); registered = false;
                try {
                    endpoint = BinderAccess.connect(ReadContract.SYSTEM_SERVICE, ReadContract.SYSTEM_DESCRIPTOR,
                            new BinderAccess.Sink() {
                                public void event(String type, JSONObject j) {
                                    if ("endpoint_dead".equals(type) && session.get() == epoch) invalidate();
                                }
                                public void datc(float[] v, int[] s, long t) { }
                            });
                    log("endpoint", endpoint.asJson());
                    if (endpoint.binder == null) throw new IllegalStateException("system unavailable");
                    JSONObject generation = BinderAccess.read(endpoint, 34, false);
                    log("generation", generation);
                    if (!generation.optBoolean("ok") || !(generation.opt("value") instanceof Number)) {
                        throw new IllegalStateException("generation unavailable");
                    }
                    int genVal = ((Number) generation.opt("value")).intValue();
                    if (genVal < 0) throw new IllegalStateException("invalid generation");
                    candbGeneration = genVal;
                    policy.generation(candbGeneration);

                    reverse = reverseWatch(epoch);
                    if (!reverse.start()) throw new IllegalStateException("reverse subscription");

                    capture = new DriveModeCapture(new DriveModeCapture.Sink() {
                        public boolean emit(String type, JSONObject j) {
                            if ("drive_mode_register".equals(type) && "system".equals(j.optString("source"))) {
                                registered = j.optBoolean("ok");
                            }
                            log(type, j);
                            return true;
                        }
                    }, new DriveModeCapture.Realtime() {
                        public void mode(DriveModeData value, long at) {
                            applyDriveMode(epoch, value, at, false);
                        }
                    });
                    capture.generation(generation);
                    capture.start(endpoint.binder, null);
                    if (!registered || !current(epoch)) throw new IllegalStateException("mode subscription");

                    long now = SystemClock.elapsedRealtimeNanos();
                    lastStep = now;
                    long lastCachePoll = -1L;
                    while (current(epoch)) {
                        now = SystemClock.elapsedRealtimeNanos();
                        if (!host.screenOn()) {
                            lastStep = now;
                            capture.drain();
                            while (reversals.poll() != null) { }
                            if (capture.systemRejected()) break;
                            Thread.sleep(250);
                            continue;
                        }
                        synchronized (callbackGate) {
                            now = SystemClock.elapsedRealtimeNanos();
                            if (now < lastStep || now - lastStep > 1500000000L && !wake.fresh(now)) break;
                            lastStep = now;
                        }
                        policy.enabled(host.enabled());

                        // Periodic read-only cache refresh (tx 49) keeps K8 My Drive engine/susp/steer fresh.
                        if (lastCachePoll < 0 || now - lastCachePoll >= 500000000L) {
                            InitialModeCache.Result cached = InitialModeCache.read(endpoint.binder);
                            long end = SystemClock.elapsedRealtimeNanos();
                            if (!cached.ok || end - now > 250000000L) break;
                            if (!current(epoch)) break;
                            if (cached.data != null) {
                                applyDriveMode(epoch, cached.data, end, true);
                            } else {
                                AutoModeFeed.contact(end);
                                policy.contact(end);
                                lastModeAtNs = end;
                            }
                            lastCachePoll = end;
                        }

                        capture.drain();
                        if (capture.systemRejected()) break;
                        for (int i = 0; i < 32; i++) {
                            ReverseEvent r = reversals.poll();
                            if (r == null) break;
                            JSONObject j = info("reverse", r.value);
                            try { j.put("arrival_ns", r.at); } catch (Exception ignored) { }
                            log("reverse_callback", j);
                        }
                        if (!current(epoch)) break;
                        if (policy.takeReverseRefresh()) {
                            reverse.close();
                            if (!current(epoch)) break;
                            reverse = reverseWatch(epoch);
                            if (!reverse.start()) break;
                            log("reverse_refreshed", info("cached_off_required", true));
                        }
                        dispatchReady(epoch);
                        state(policy.status(SystemClock.elapsedRealtimeNanos()));
                        Thread.sleep(100);
                    }
                } catch (Exception error) {
                    log("monitor_retry", info("error", error.getClass().getSimpleName()));
                } finally {
                    disconnect();
                }
                if (running()) {
                    state("차량 모드 연결 확인 중");
                    Thread.sleep(1000);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            state("SPORT 감시 재시도 대기");
            log("monitor_error", info("error", e.getClass().getSimpleName()));
        } finally {
            try { disconnect(); } finally { LEASE.set(false); }
        }
    }
}
