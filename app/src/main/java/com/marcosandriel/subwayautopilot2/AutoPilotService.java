package com.marcosandriel.subwayautopilot2;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AutoPilotService extends AccessibilityService {
    static final String GAME_PACKAGE = "com.kiloo.subwaysurf";
    // Android 11+ refuses screenshots requested less than 333 ms apart.
    private static final long TICK_MS = 360L;
    private static final long COOLDOWN_MS = 450L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Brain brain = new Brain();
    private ExecutorService worker;
    private WindowManager windows;
    private LinearLayout panel;
    private TextView status;
    private Button toggle;

    private String lastAppPackage = "";
    private boolean running, busy, moving;
    private int session, missed;
    private long lastMoveAt;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        worker = Executors.newSingleThreadExecutor();
        PilotLog.add(this, "Service connected");
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String pkg = event.getPackageName().toString();
        // Our overlay and system pop-ups must not count as leaving the game.
        if (!pkg.equals(getPackageName()) && !pkg.equals("com.android.systemui")) {
            lastAppPackage = pkg;
        }
    }

    @Override
    public void onInterrupt() { stop("Service interrupted"); }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        running = false;
        hidePanel();
        if (worker != null) worker.shutdown();
        PilotLog.add(this, "Service stopped");
        super.onDestroy();
    }

    private boolean gameInFront() {
        AccessibilityWindowInfo top = null;
        for (AccessibilityWindowInfo window : getWindows()) {
            // A focused system window is the notification shade, power menu, and so on.
            if (window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && window.isFocused()) {
                return false;
            }
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                    && (top == null || window.getLayer() > top.getLayer())) {
                top = window;
            }
        }
        if (top != null) {
            AccessibilityNodeInfo root = top.getRoot();
            if (root != null && root.getPackageName() != null) {
                return GAME_PACKAGE.contentEquals(root.getPackageName());
            }
        }
        // Some Unity screens expose no node tree; use the last window event instead.
        return GAME_PACKAGE.equals(lastAppPackage);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            handler.postDelayed(this, TICK_MS);
            if (gameInFront()) {
                missed = 0;
                showPanel();
                if (running && !busy && !moving
                        && SystemClock.uptimeMillis() - lastMoveAt >= COOLDOWN_MS) {
                    capture();
                }
            } else {
                if (running) stop("Stopped: left the game");
                if (++missed >= 3) hidePanel();
            }
        }
    };

    private void capture() {
        busy = true;
        final int mySession = session;
        final int lane = brain.lane;
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, worker, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    read(result, mySession, lane);
                }

                @Override public void onFailure(int errorCode) {
                    handler.post(() -> fail("Screenshot failed, code " + errorCode));
                }
            });
        } catch (RuntimeException error) {
            fail("Could not take screenshot: " + error);
        }
    }

    /** Runs on the worker thread. */
    private void read(ScreenshotResult result, int mySession, int lane) {
        Bitmap hardware = null, copy = null;
        try {
            hardware = Bitmap.wrapHardwareBuffer(result.getHardwareBuffer(), result.getColorSpace());
            if (hardware != null) copy = hardware.copy(Bitmap.Config.ARGB_8888, false);
            if (copy == null) {
                handler.post(() -> fail("Screenshot was empty"));
                return;
            }
            final Bitmap image = copy;
            final int w = image.getWidth(), h = image.getHeight();
            final Brain.Frame seen = Brain.look(image::getPixel, w, h, lane);
            handler.post(() -> act(seen, w, h, mySession));
        } catch (RuntimeException error) {
            handler.post(() -> fail("Could not read screen: " + error));
        } finally {
            if (copy != null) copy.recycle();
            if (hardware != null) hardware.recycle();
            result.getHardwareBuffer().close();
        }
    }

    private void fail(String message) {
        busy = false;
        PilotLog.add(this, message);
        setStatus(message);
    }

    private void act(Brain.Frame seen, int w, int h, int mySession) {
        busy = false;
        // STOP may have been tapped, or the game closed, while the frame was processing.
        if (!running || mySession != session || !gameInFront()) return;

        float motion = brain.motion(seen);
        Brain.Move move = brain.decide(seen);
        String line = String.format(Locale.US, "lane=%d near L/C/R=%.2f %.2f %.2f move=%.2f -> %s",
                brain.lane, seen.obstacle[0], seen.obstacle[1], seen.obstacle[2], motion, move);
        PilotLog.add(this, line);
        setStatus(line);
        if (move != Brain.Move.NONE) swipe(move, w, h);
    }

    private void swipe(Brain.Move move, int w, int h) {
        Path path = new Path();
        if (move == Brain.Move.LEFT || move == Brain.Move.RIGHT) {
            int direction = move == Brain.Move.LEFT ? -1 : 1;
            path.moveTo(w * 0.5f, h * 0.73f);
            path.lineTo(w * (0.5f + direction * 0.25f), h * 0.73f);
        } else {
            boolean up = move == Brain.Move.JUMP;
            path.moveTo(w * 0.5f, h * (up ? 0.78f : 0.48f));
            path.lineTo(w * 0.5f, h * (up ? 0.48f : 0.78f));
        }
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 90))
                .build();
        final int mySession = session;
        moving = true;
        lastMoveAt = SystemClock.uptimeMillis();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription done) {
                moving = false;
                if (mySession == session) brain.moved(move);
            }

            @Override public void onCancelled(GestureDescription done) {
                moving = false;
                PilotLog.add(AutoPilotService.this, "Gesture cancelled: " + move);
            }
        }, handler);
        if (!accepted) {
            moving = false;
            PilotLog.add(this, "Gesture rejected: " + move);
        }
    }

    private void start() {
        session++;
        brain.reset();
        lastMoveAt = 0L;
        running = true;
        PilotLog.add(this, "Pilot started");
        setStatus("Running");
        if (toggle != null) toggle.setText("STOP");
    }

    private void stop(String reason) {
        session++;
        running = false;
        PilotLog.add(this, reason);
        setStatus(reason);
        if (toggle != null) toggle.setText("START");
    }

    private void setStatus(String text) {
        if (status != null) status.setText(text);
    }

    private void showPanel() {
        if (panel != null || windows == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 14, 20, 14);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xE51B2230);
        background.setCornerRadius(24f);
        box.setBackground(background);

        TextView title = new TextView(this);
        title.setText("AUTO PILOT  (drag me)");
        title.setTextColor(Color.WHITE);
        title.setTextSize(12f);
        box.addView(title);

        status = new TextView(this);
        status.setText("Start a run, then tap START");
        status.setTextColor(0xFFE2E8F0);
        status.setTextSize(9f);
        box.addView(status);

        toggle = new Button(this);
        toggle.setText("START");
        toggle.setOnClickListener(v -> {
            if (running) stop("Stopped");
            else start();
        });
        box.addView(toggle);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = 16;
        params.y = 160;

        final float[] down = new float[4];
        title.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                down[0] = event.getRawX();
                down[1] = event.getRawY();
                down[2] = params.x;
                down[3] = params.y;
            } else if (event.getAction() == MotionEvent.ACTION_MOVE && panel != null) {
                // Keep the panel out of the area the bot reads and swipes.
                int limit = (int) (getResources().getDisplayMetrics().heightPixels * 0.30f);
                params.x = (int) (down[2] + event.getRawX() - down[0]);
                params.y = Math.max(0, Math.min(limit, (int) (down[3] + event.getRawY() - down[1])));
                windows.updateViewLayout(panel, params);
            }
            return true;
        });

        try {
            windows.addView(box, params);
            panel = box;
        } catch (RuntimeException error) {
            PilotLog.add(this, "Overlay failed: " + error);
        }
    }

    private void hidePanel() {
        if (panel != null) {
            try {
                windows.removeView(panel);
            } catch (IllegalArgumentException ignored) {
                // Android already removed it.
            }
        }
        panel = null;
        status = null;
        toggle = null;
    }
}
