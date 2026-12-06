package com.grandeur5w.performance;

/**
 * Pure K8 GL3HEV drive mode & independent My Drive subsystem latch
 * (Powertrain/Engine, Suspension/ECS, Steering/MDPS).
 */
final class ModeLatch {
    private String label, engineMode, suspensionMode, steeringMode;
    private long eventAt = -1;
    private boolean supported;
    private int generation = 1;
    private long lastInputAt = -1;

    synchronized void generation(boolean value) {
        supported = value;
        if (!value) clear();
    }

    synchronized void generationLevel(int gen) {
        supported = gen >= 0;
        generation = gen >= 0 ? gen : 1;
        if (!supported) clear();
    }

    synchronized void accept(int valid, int raw, long at) {
        accept(valid, raw, generation, -1, -1, -1, at);
    }

    synchronized void accept(int valid, int raw, int gen, int fbEngine, int fbSuspension, int fbSteering, long at) {
        if (!supported || at < lastInputAt) return;
        lastInputAt = at;
        if (valid == 0) { clear(); return; }
        if (raw == 15) return;
        int g = gen >= 0 ? gen : generation;
        String mapped = mapDriveMode(raw, g);
        label = mapped;
        eventAt = mapped == null ? -1 : at;
        if (mapped == null) {
            engineMode = suspensionMode = steeringMode = null;
            return;
        }
        if ("MY DRIVE".equals(mapped)) {
            engineMode = mapEngineFeedback(fbEngine);
            suspensionMode = mapTwoStepFeedback(fbSuspension);
            steeringMode = mapTwoStepFeedback(fbSteering);
        } else if ("SPORT".equals(mapped) || "SPORT+".equals(mapped)) {
            engineMode = "SPORT";
            suspensionMode = "SPORT";
            steeringMode = "SPORT";
        } else if ("ECO".equals(mapped)) {
            engineMode = "ECO";
            suspensionMode = "NORMAL";
            steeringMode = "NORMAL";
        } else if ("SMART".equals(mapped)) {
            engineMode = "SMART";
            suspensionMode = "NORMAL";
            steeringMode = "NORMAL";
        } else {
            engineMode = "NORMAL";
            suspensionMode = "NORMAL";
            steeringMode = "NORMAL";
        }
    }

    static String mapDriveMode(int raw, int gen) {
        if (gen > 0) {
            switch (raw) {
                case 1: return "NORMAL";
                case 2: return "ECO";
                case 3: return "SPORT";
                case 4: return "SPORT+";
                case 5: return "SMART";
                case 6: return "MY DRIVE";
                default: return null;
            }
        }
        switch (raw) {
            case 0: return "NORMAL";
            case 1: return "SPORT";
            case 2: return "ECO";
            case 3: return "SPORT+";
            case 4: return "MY DRIVE";
            case 5: return "SMART";
            default: return null;
        }
    }

    /** K8 verified feedback values: powertrain 4=ECO, 2=NORMAL, 5=SPORT. */
    static String mapEngineFeedback(int fb) {
        switch (fb) {
            case 4: return "ECO";
            case 5: return "SPORT";
            case 2: return "NORMAL";
            default: return "NORMAL";
        }
    }

    /** K8 verified feedback values: suspension/steering 2=NORMAL, 5=SPORT. */
    static String mapTwoStepFeedback(int fb) {
        switch (fb) {
            case 5: return "SPORT";
            case 2: return "NORMAL";
            default: return "NORMAL";
        }
    }

    synchronized void clear() {
        label = engineMode = suspensionMode = steeringMode = null;
        eventAt = -1;
    }

    synchronized String value(boolean live) {
        if (!live) clear();
        return supported && live ? label : null;
    }

    synchronized String engineMode(boolean live) {
        if (!live) clear();
        return supported && live ? engineMode : null;
    }

    synchronized String suspensionMode(boolean live) {
        if (!live) clear();
        return supported && live ? suspensionMode : null;
    }

    synchronized String steeringMode(boolean live) {
        if (!live) clear();
        return supported && live ? steeringMode : null;
    }

    synchronized boolean engineSport(boolean live) {
        return "SPORT".equals(engineMode(live));
    }

    synchronized long eventAt() { return eventAt; }
}
