package com.marcosandriel.subwayautopilot2;

/** Screen reading and move selection. Plain Java, so it can be tested without a phone. */
final class Brain {
    interface Pixels { int get(int x, int y); }

    enum Move { NONE, LEFT, RIGHT, JUMP, ROLL }

    // Tune these if the bot reacts too much or too little.
    static final float LANE_THREAT = 0.14f;
    static final float MIN_ADVANTAGE = 0.035f;
    static final float BLOCKED_CURRENT = 0.29f;
    static final float BLOCKED_BEST = 0.25f;

    /** 0 = left, 1 = center, 2 = right. A run starts in the center. */
    int lane = 1;
    final float[] far = new float[3];
    final float[] near = new float[3];

    void reset() { lane = 1; }

    float risk(int i) { return far[i] * 0.42f + near[i] * 0.58f; }

    void look(Pixels p, int w, int h) {
        for (int i = 0; i < 3; i++) {
            far[i] = score(p, w, h, i, 0.50f, 0.65f);
            near[i] = score(p, w, h, i, 0.65f, 0.765f);
        }
    }

    Move decide() {
        int safest = 0;
        for (int i = 1; i < 3; i++) if (risk(i) < risk(safest)) safest = i;

        float current = risk(lane);
        int next = lane + Integer.signum(safest - lane);
        if (next != lane && current > LANE_THREAT && current - risk(next) > MIN_ADVANTAGE) {
            return next < lane ? Move.LEFT : Move.RIGHT;
        }
        if (current > BLOCKED_CURRENT && risk(safest) > BLOCKED_BEST) {
            return near[lane] >= far[lane] ? Move.JUMP : Move.ROLL;
        }
        return Move.NONE;
    }

    /** Call only after Android confirms the gesture was completed. */
    void moved(Move move) {
        if (move == Move.LEFT) lane = Math.max(0, lane - 1);
        if (move == Move.RIGHT) lane = Math.min(2, lane + 1);
    }

    private static float score(Pixels p, int w, int h, int laneIndex, float top, float bottom) {
        int edges = 0, saturated = 0, count = 0;
        long sum = 0L, squares = 0L;
        int y0 = Math.max(2, (int) (h * top));
        int y1 = Math.min(h - 4, (int) (h * bottom));
        for (int y = y0; y <= y1; y += 5) {
            float progress = Math.max(0f, Math.min(1f, (y / (float) h - 0.46f) / 0.31f));
            float spread = 0.095f + 0.155f * progress;
            float center = 0.5f + (laneIndex - 1) * spread;
            int cx = (int) (w * center);
            int half = Math.max(8, (int) (w * (0.052f + 0.020f * progress)));
            for (int x = Math.max(2, cx - half); x <= Math.min(w - 4, cx + half); x += 5) {
                int c = p.get(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int lum = luminance(c);
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                int saturation = max == 0 ? 0 : (max - min) * 100 / max;
                if (Math.abs(lum - luminance(p.get(x + 3, y)))
                        + Math.abs(lum - luminance(p.get(x, y + 3))) > 58) edges++;
                if (saturation > 42 && max > 70) saturated++;
                sum += lum;
                squares += (long) lum * lum;
                count++;
            }
        }
        if (count == 0) return 0f;
        float mean = sum / (float) count;
        float variance = Math.max(0f, squares / (float) count - mean * mean);
        float deviation = Math.min(1f, (float) Math.sqrt(variance) / 75f);
        return 0.46f * edges / count + 0.24f * saturated / count + 0.30f * deviation;
    }

    private static int luminance(int c) {
        return (((c >> 16) & 255) * 30 + ((c >> 8) & 255) * 59 + (c & 255) * 11) / 100;
    }
}
