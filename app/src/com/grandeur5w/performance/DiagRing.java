package com.grandeur5w.performance;

/**
 * Pure process-wide ring of recent diagnostic lines (dashboard samples and events) for the
 * "로그 저장" button. Survives reconnects; bounded by line count and characters. No Android.
 */
final class DiagRing {
    static final int LINES = 4000;
    static final int CHAR_BUDGET = 3000000;
    private static final DiagRing SHARED = new DiagRing();
    static DiagRing shared() { return SHARED; }

    private final String[] lines = new String[LINES];
    private int head, size;
    private long chars, dropped;

    synchronized void add(String line) {
        if (line == null) return;
        if (line.length() > 20000) line = line.substring(0, 20000) + "…";
        while (size > 0 && (size == LINES || chars + line.length() > CHAR_BUDGET)) {
            chars -= lines[head].length();
            lines[head] = null;
            head = (head + 1) % LINES;
            size--;
            dropped++;
        }
        lines[(head + size) % LINES] = line;
        size++;
        chars += line.length();
    }

    synchronized int size() { return size; }

    synchronized void dump(StringBuilder out) {
        out.append("# DASHBOARD SAMPLES / EVENTS (oldest first) lines=").append(size).append(" dropped=").append(dropped).append('\n');
        for (int i = 0; i < size; i++) out.append(lines[(head + i) % LINES]).append('\n');
    }
}
