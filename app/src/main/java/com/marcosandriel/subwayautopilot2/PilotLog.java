package com.marcosandriel.subwayautopilot2;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small private log file, rotated so it cannot grow without limit. */
final class PilotLog {
    private static final long MAX_BYTES = 200_000L;

    static synchronized void add(Context context, String message) {
        Log.i("AutoPilot", message);
        File file = file(context);
        if (file.length() > MAX_BYTES) {
            File old = old(context);
            old.delete();
            file.renameTo(old);
        }
        String line = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date())
                + "  " + message + "\n";
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.write(line.getBytes(StandardCharsets.UTF_8));
        } catch (IOException error) {
            Log.w("AutoPilot", "Could not write log", error);
        }
    }

    /** Returns the newest part of the log. */
    static synchronized String tail(Context context, int maxChars) {
        String text = read(old(context)) + read(file(context));
        return text.length() <= maxChars ? text : text.substring(text.length() - maxChars);
    }

    static synchronized void clear(Context context) {
        file(context).delete();
        old(context).delete();
    }

    private static String read(File file) {
        if (!file.exists()) return "";
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException error) {
            return "Could not read log: " + error.getMessage() + "\n";
        }
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "pilot.log"); }
    private static File old(Context c) { return new File(c.getFilesDir(), "pilot.old.log"); }
}
