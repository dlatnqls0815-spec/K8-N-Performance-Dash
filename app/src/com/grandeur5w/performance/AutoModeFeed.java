package com.grandeur5w.performance;

/** K8 GL3HEV drive mode + My Drive individual feedback feed (engine/suspension/steering). */
final class AutoModeFeed {
    private static boolean active, initial;
    private static long health = -1, at = -1, observedEnd = -1, revision;
    private static int valid, raw = -1, generation = 1;
    private static int fbEngine = -1, fbSuspension = -1, fbSteering = -1;

    static synchronized void clear() {
        active = false;
        initial = false;
        health = -1;
        at = -1;
        observedEnd = -1;
        valid = 0;
        raw = -1;
        fbEngine = -1;
        fbSuspension = -1;
        fbSteering = -1;
        revision++;
    }

    static synchronized void contact(long now) {
        active = true;
        health = now;
    }

    static synchronized boolean hasSignal() { return at >= 0; }

    static synchronized void mode(int v, int r, long now) {
        mode(v, r, generation, fbEngine, fbSuspension, fbSteering, now, false);
    }

    static synchronized void mode(int v, int r, int gen, int eng, int susp, int steer, long now, boolean cache) {
        if (now < at) return;
        if (v != 0 && r == 15) return;
        valid = v;
        raw = r;
        if (gen >= 0) generation = gen;
        fbEngine = eng;
        fbSuspension = susp;
        fbSteering = steer;
        at = now;
        observedEnd = now;
        initial = cache;
        active = true;
        health = now;
        revision++;
    }

    static synchronized boolean initial(int v, int r, long start, long end) {
        if (!active || at >= 0 || v == 0 || r < 0 || r > 6 || start < 0 || end < start
                || start < health || end - health >= AutoSportPolicy.CONTACT_TTL_NS) return false;
        valid = v;
        raw = r;
        at = start;
        observedEnd = end;
        initial = true;
        revision++;
        return true;
    }

    static synchronized Observation read(long now) {
        boolean live = active && health >= 0 && now >= health && now - health < GatewayModeGate.TTL_NS;
        long remaining = live ? (GatewayModeGate.TTL_NS - (now - health)) / 1000000L : 0;
        return new Observation(live, valid, raw, generation, fbEngine, fbSuspension, fbSteering,
                at, observedEnd, revision, initial, remaining);
    }

    static final class Observation {
        final boolean healthy, initial;
        final int valid, raw, generation, fbEngine, fbSuspension, fbSteering;
        final long at, observedEnd, revision, remainingHealthMs;

        Observation(boolean h, int v, int r, int gen, int eng, int susp, int steer,
                    long a, long e, long rev, boolean cache, long remaining) {
            healthy = h;
            valid = v;
            raw = r;
            generation = gen;
            fbEngine = eng;
            fbSuspension = susp;
            fbSteering = steer;
            at = a;
            observedEnd = e;
            revision = rev;
            initial = cache;
            remainingHealthMs = remaining;
        }
    }
}
