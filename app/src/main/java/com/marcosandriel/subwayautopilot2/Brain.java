package com.marcosandriel.subwayautopilot2;

/** Screen reading and move selection. Plain Java, so it can be tested without a phone. */
final class Brain {
    interface Pixels { int get(int x, int y); }

    enum Move { NONE, LEFT, RIGHT, JUMP, ROLL }

    /** What one screenshot showed. */
    static final class Frame {
        /** Screen height (0..1) of the nearest obstacle's base per lane. Bigger is closer, 0 is clear. */
        final float[] obstacle = new float[3];
        /** Coarse brightness grid, used to tell whether the game is actually running. */
        int[] grid;
    }

    // The band searched for obstacles. It ends above the character's head.
    private static final float NEAR = 0.53f, FAR = 0.30f, STEP = 0.01f;
    // Measured from a 1080x2392 recording taken in the center lane.
    private static final float HORIZON = 0.19f, LANE_SPREAD = 1.05f;
    // ESTIMATE: how far the camera follows the character into a side lane.
    private static final float CAMERA_FOLLOW = 0.7f;

    static final float REACT_AT = 0.37f;   // start dodging
    static final float JUMP_AT = 0.46f;    // no free lane: jump
    static final float STILL = 0.20f;      // less change than this means countdown, pause or menu

    /** 0 = left, 1 = center, 2 = right. A run starts in the center. */
    int lane = 1;
    private int[] previous;

    void reset() {
        lane = 1;
        previous = null;
    }

    static Frame look(Pixels p, int w, int h, int lane) {
        Frame frame = new Frame();
        int ground = groundColor(p, w, h);
        for (int i = 0; i < 3; i++) frame.obstacle[i] = firstObstacle(p, w, h, ground, i, lane);

        frame.grid = new int[24 * 24];
        for (int row = 0; row < 24; row++) {
            for (int col = 0; col < 24; col++) {
                int x = (int) (w * (0.05f + 0.90f * col / 23f));
                int y = (int) (h * (FAR + (NEAR - FAR) * row / 23f));
                frame.grid[row * 24 + col] = brightness(p.get(x, y));
            }
        }
        return frame;
    }

    /** Share of the grid that changed since the previous frame. */
    float motion(Frame frame) {
        if (previous == null) return 0f;
        int changed = 0;
        for (int i = 0; i < frame.grid.length; i++) {
            if (Math.abs(frame.grid[i] - previous[i]) > 18) changed++;
        }
        return changed / (float) frame.grid.length;
    }

    Move decide(Frame frame) {
        float motion = motion(frame);
        previous = frame.grid;
        // A swipe during a countdown is ignored by the game and would corrupt the lane count.
        if (motion < STILL) return Move.NONE;

        float current = frame.obstacle[lane];
        if (current < REACT_AT) return Move.NONE;

        int best = -1;
        for (int next = lane - 1; next <= lane + 1; next += 2) {
            if (next < 0 || next > 2) continue;
            float there = frame.obstacle[next];
            if (there < current - 0.03f && there < JUMP_AT
                    && (best < 0 || there < frame.obstacle[best])) {
                best = next;
            }
        }
        if (best >= 0) return best < lane ? Move.LEFT : Move.RIGHT;
        return current >= JUMP_AT ? Move.JUMP : Move.NONE;
    }

    /** Call only after Android confirms the gesture was completed. */
    void moved(Move move) {
        if (move == Move.LEFT) lane = Math.max(0, lane - 1);
        if (move == Move.RIGHT) lane = Math.min(2, lane + 1);
    }

    /** Horizontal position (0..1) of a lane at screen height y, seen from the player's lane. */
    static float laneX(int target, int playerLane, float y) {
        float middle = 0.475f - 0.15f * (0.50f - y);
        float offset = (target - 1) - CAMERA_FOLLOW * (playerLane - 1);
        return middle + offset * LANE_SPREAD * (y - HORIZON);
    }

    private static float firstObstacle(Pixels p, int w, int h, int ground, int target, int playerLane) {
        int run = 0;
        float base = 0f;
        for (float y = NEAR; y >= FAR; y -= STEP) {
            float center = laneX(target, playerLane, y);
            float half = 0.20f * LANE_SPREAD * (y - HORIZON);
            int blocked = 0, total = 0;
            for (int k = -4; k <= 4; k++) {
                int x = (int) (w * (center + half * k / 4f));
                if (x < 0 || x >= w) continue;
                total++;
                if (!isGround(p.get(x, (int) (h * y)), ground)) blocked++;
            }
            if (total >= 5 && blocked > total * 0.6f) {
                if (run++ == 0) base = y;
                // Require some height so that flat things like sleepers are skipped.
                if (run >= 4) return base;
            } else {
                run = 0;
            }
        }
        return 0f;
    }

    /** Most common color on the track in front of and beside the player. */
    private static int groundColor(Pixels p, int w, int h) {
        int[] count = new int[512];
        long[] red = new long[512], green = new long[512], blue = new long[512];
        for (int y = (int) (h * 0.45f); y < (int) (h * 0.85f); y += 12) {
            for (int x = (int) (w * 0.20f); x < (int) (w * 0.75f); x += 12) {
                int c = p.get(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int bin = (r >> 5) << 6 | (g >> 5) << 3 | (b >> 5);
                count[bin]++;
                red[bin] += r;
                green[bin] += g;
                blue[bin] += b;
            }
        }
        int top = 0;
        for (int i = 1; i < 512; i++) if (count[i] > count[top]) top = i;
        int n = Math.max(1, count[top]);
        return (int) (red[top] / n) << 16 | (int) (green[top] / n) << 8 | (int) (blue[top] / n);
    }

    private static boolean isGround(int c, int ground) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        if (r > 190 && g > 110 && b < 120) return true; // coins are not obstacles
        return Math.abs(r - ((ground >> 16) & 255)) + Math.abs(g - ((ground >> 8) & 255))
                + Math.abs(b - (ground & 255)) < 100;
    }

    private static int brightness(int c) {
        return (((c >> 16) & 255) * 30 + ((c >> 8) & 255) * 59 + (c & 255) * 11) / 100;
    }
}
