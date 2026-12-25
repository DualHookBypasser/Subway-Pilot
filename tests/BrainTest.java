package com.marcosandriel.subwayautopilot2;

public class BrainTest {
    static final int W = 1080, H = 2400;
    static int noise(int x, int y) { return ((x / 6 + y / 6) % 2 == 0) ? 0xFFFF2020 : 0xFF101010; }
    static int laneOf(int x) { return x < 420 ? 0 : x > 660 ? 2 : 1; }

    static Brain.Move run(int startLane, boolean left, boolean center, boolean right) {
        Brain b = new Brain();
        b.lane = startLane;
        boolean[] blocked = {left, center, right};
        b.look((x, y) -> blocked[laneOf(x)] ? noise(x, y) : 0xFF808080, W, H);
        return b.decide();
    }

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
    }

    public static void main(String[] args) {
        check("clear track does nothing", run(1, false, false, false) == Brain.Move.NONE);
        check("dodges left of a center obstacle", run(1, false, true, false) == Brain.Move.LEFT);
        check("dodges right when left is blocked", run(1, true, true, false) == Brain.Move.RIGHT);
        check("returns from left lane", run(0, true, false, false) == Brain.Move.RIGHT);
        Brain.Move all = run(1, true, true, true);
        check("jumps or rolls when all blocked", all == Brain.Move.JUMP || all == Brain.Move.ROLL);
        Brain b = new Brain();
        b.moved(Brain.Move.LEFT);
        b.moved(Brain.Move.LEFT);
        check("lane stays in range", b.lane == 0);
    }
}
