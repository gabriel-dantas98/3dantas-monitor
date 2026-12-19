package br.com.gdantas.watch;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Main-thread only. Keep phases under a local digest so a list reorder cannot cross two printers. */
final class PrintAlerts {
    private static String slot(String id){
        try{
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(
                    id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return "phase."+java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static final String ENABLED = "enabled";

    private PrintAlerts() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("print_alerts", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return prefs(c).getBoolean(ENABLED, true);
    }

    static void setEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(ENABLED, enabled).apply();
    }

    static void reset(Context c) {
        prefs(c).edit().clear().putBoolean(ENABLED,enabled(c)).apply();
    }

    static boolean tracking(Context c) {
        if (!Session.exists(c)) return false;
        SharedPreferences p = prefs(c);
        for(String key:p.getAll().keySet())if(key.startsWith("phase."))return true;
        return false;
    }

    // Also used by the JVM tests. The order resolves simultaneous changes with one buzz.
    enum Event { NONE, FINISHED, PAUSED, FAILED }

    static Event advance(String[] phases, Reading[] rows, long now) {
        Event result = Event.NONE;
        if (rows == null) return result;
        for (int i = 0; i < Math.min(rows.length, phases.length); i++) {
            Reading row = rows[i];
            if (row == null || row.old(now)) continue;
            boolean printing = "printing".equals(phases[i]);
            boolean active = printing || "paused".equals(phases[i]);
            Event event = Event.NONE;
            switch (row.state) {
                case "printing":
                    phases[i] = "printing";
                    break;
                case "paused":
                    if (printing) event = Event.PAUSED;
                    phases[i] = "paused";
                    break;
                case "finished":
                case "failed":
                    if (active) event = "finished".equals(row.state) ? Event.FINISHED : Event.FAILED;
                    phases[i] = null;
                    break;
                case "idle":
                    phases[i] = null;
                    break;
                default:
                    // Missing telemetry and offline reports cannot confirm the end of a print.
                    break;
            }
            if (event.ordinal() > result.ordinal()) result = event;
        }
        return result;
    }

    static void observe(Context c, Reading[] rows) {
        if (!Session.exists(c)) return;
        SharedPreferences p = prefs(c);
        String[] phases=new String[rows.length];
        for(int i=0;i<rows.length;i++)phases[i]=p.getString(slot(rows[i].key),null);
        Event event = advance(phases, rows, System.currentTimeMillis());
        SharedPreferences.Editor edit=p.edit().clear().putBoolean(ENABLED,enabled(c));
        for(int i=0;i<rows.length;i++)if(phases[i]!=null)edit.putString(slot(rows[i].key),phases[i]);
        edit.apply();
        if (event != Event.NONE && enabled(c)) notifyWatch(c, event);
    }

    @SuppressWarnings("deprecation")
    private static void notifyWatch(Context c, Event event) {
        Vibrator vibrator = c.getSystemService(Vibrator.class);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        long[] pattern = event == Event.FAILED ? new long[]{0, 75, 80, 75, 80, 75}
                : event == Event.PAUSED ? new long[]{0, 60, 100, 60} : new long[]{0, 120};
        VibrationEffect effect = VibrationEffect.createWaveform(pattern, -1);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION));
            } else {
                vibrator.vibrate(effect, new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
            }
        } catch (SecurityException ignored) {
            // Vibration is optional. A denied alert must not interrupt monitoring or retry.
        }
    }
}
