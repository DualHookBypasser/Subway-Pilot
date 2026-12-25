package com.marcosandriel.subwayautopilot2;

public class BrainTest {
    static Brain.Frame frame(float l, float c, float r, int shade) {
        Brain.Frame f = new Brain.Frame();
        f.obstacle[0] = l;
        f.obstacle[1] = c;
        f.obstacle[2] = r;
        f.grid = new int[576];
        java.util.Arrays.fill(f.grid, shade);
        return f;
    }

    /** Decision on a second, changed frame, i.e. while the game is running. */
    static Brain.Move running(int lane, float l, float c, float r) {
        Brain b = new Brain();
        b.lane = lane;
        b.decide(frame(0, 0, 0, 10));
        return b.decide(frame(l, c, r, 200));
    }

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
    }

    public static void main(String[] args) {
        check("clear track does nothing", running(1, 0, 0, 0) == Brain.Move.NONE);
        check("far obstacle waits", running(1, 0, 0.33f, 0) == Brain.Move.NONE);
        check("dodges left", running(1, 0, 0.42f, 0.45f) == Brain.Move.LEFT);
        check("dodges right", running(1, 0.45f, 0.42f, 0) == Brain.Move.RIGHT);
        check("returns from left lane", running(0, 0.42f, 0, 0) == Brain.Move.RIGHT);
        check("jumps when all blocked", running(1, 0.50f, 0.50f, 0.50f) == Brain.Move.JUMP);
        Brain still = new Brain();
        still.decide(frame(0, 0.45f, 0, 10));
        check("frozen screen does nothing", still.decide(frame(0, 0.45f, 0, 10)) == Brain.Move.NONE);
        Brain b = new Brain();
        b.moved(Brain.Move.LEFT);
        b.moved(Brain.Move.LEFT);
        check("lane stays in range", b.lane == 0);
    }
}
