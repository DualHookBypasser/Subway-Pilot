package com.marcosandriel.subwayautopilot2;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView state, log;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 100, 40, 80);

        state = text(box, 18f);
        text(box, 14f).setText("1. Enable the permission (it also provides the overlay).\n"
                + "2. Open Subway Surfers and start a run.\n"
                + "3. Tap START on the floating panel.\n\n"
                + "Toggle greyed out? Open App info, tap the menu, then Allow restricted settings.");

        button(box, "ENABLE AUTO PILOT + OVERLAY",
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(box, "APP INFO", () -> startActivity(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null))));
        button(box, "OPEN SUBWAY SURFERS", () -> {
            Intent game = getPackageManager()
                    .getLaunchIntentForPackage(AutoPilotService.GAME_PACKAGE);
            if (game != null) startActivity(game);
            else Toast.makeText(this, "Subway Surfers is not installed", Toast.LENGTH_LONG).show();
        });
        button(box, "COPY LOG", () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText("Auto Pilot log", PilotLog.tail(this, 50_000)));
            Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
        });
        button(box, "CLEAR LOG", () -> {
            PilotLog.clear(this);
            refresh();
        });
        log = text(box, 10f);
        log.setTextIsSelectable(true);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean enabled = false;
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (info.getResolveInfo().serviceInfo.packageName.equals(getPackageName())) enabled = true;
        }
        state.setText(enabled ? "Permission: ON" : "Permission: OFF");
        log.setText(PilotLog.tail(this, 6_000));
    }

    private TextView text(LinearLayout parent, float size) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setPadding(0, 16, 0, 16);
        parent.addView(view);
        return view;
    }

    private void button(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        parent.addView(button);
    }
}
