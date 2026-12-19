package br.com.gdantas.watch;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.text.NumberFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Home screen snapshot. Only the monitor schedules or requests readings. */
public final class PhoneWidget extends AppWidgetProvider {
    private static final String NEXT = "br.com.gdantas.watch.NEXT_PRINTERS";
    private static final int[] SLOT = {R.id.widget_a2l_row, R.id.widget_mini_row};
    private static final int[] ICON = {R.id.widget_a2l_icon, R.id.widget_mini_icon};
    private static final int[] NAME = {R.id.widget_a2l_name, R.id.widget_mini_name};
    private static final int[] STATE = {R.id.widget_a2l_state, R.id.widget_mini_state};
    private static final int[] TIME = {R.id.widget_a2l_time, R.id.widget_mini_time};
    private static final int[] BAR = {R.id.widget_a2l_bar, R.id.widget_mini_bar};
    private static final int[] PERCENT = {R.id.widget_a2l_percent, R.id.widget_mini_percent};

    static Intent open(Context c) {
        return new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    public static boolean supportsWidgets(Context c) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(c);
            return manager != null && manager.isRequestPinAppWidgetSupported();
        } catch (SecurityException | IllegalStateException ignored) {
            return false;
        }
    }

    static int actionLabel(Context c) {
        if (supportsWidgets(c)) return R.string.phone_add_widget;
        try {
            ShortcutManager shortcuts = c.getSystemService(ShortcutManager.class);
            if (shortcuts != null && shortcuts.isRequestPinShortcutSupported())
                return R.string.phone_add_shortcut;
        } catch (SecurityException | IllegalStateException ignored) {}
        return R.string.phone_add_manual;
    }

    public static void pin(Context c) {
        try {
            if (supportsWidgets(c) && AppWidgetManager.getInstance(c).requestPinAppWidget(
                    new ComponentName(c, PhoneWidget.class), null, null)) return;
        } catch (SecurityException | IllegalStateException ignored) {
            // A launcher or work profile may reject the request after the capability check.
        }
        try {
            ShortcutManager shortcuts = c.getSystemService(ShortcutManager.class);
            if (shortcuts != null && shortcuts.isRequestPinShortcutSupported()) {
                ShortcutInfo panel = new ShortcutInfo.Builder(c, "printers")
                        .setShortLabel(c.getString(R.string.brand))
                        .setIcon(Icon.createWithResource(c, R.drawable.a2l))
                        .setIntent(open(c))
                        .build();
                if (shortcuts.requestPinShortcut(panel, null)) return;
            }
        } catch (SecurityException | IllegalStateException ignored) {
            // Fall through to manual placement.
        }
        Toast.makeText(c, R.string.widget_pin_help, Toast.LENGTH_LONG).show();
    }

    @Override public void onEnabled(Context c) { PhoneMonitor.schedule(c); }
    @Override public void onDisabled(Context c) { PhoneMonitor.schedule(c); }

    private static SharedPreferences pages(Context c) {
        return c.getSharedPreferences("printer_widget_pages", Context.MODE_PRIVATE);
    }

    @Override public void onReceive(Context c, Intent intent) {
        if (!NEXT.equals(intent.getAction())) {
            super.onReceive(c, intent);
            return;
        }
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        if (manager == null) return;
        for (int owned : manager.getAppWidgetIds(new ComponentName(c, PhoneWidget.class))) {
            if (id == owned) {
                render(c, manager, id, true);
                return;
            }
        }
    }

    @Override public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor editor = pages(c).edit();
        for (int id : ids) editor.remove(String.valueOf(id));
        editor.apply();
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        PhoneMonitor.schedule(c);
        for (int id : ids) render(c, manager, id, false);
    }

    public static void update(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        if (manager == null) return;
        for (int id : manager.getAppWidgetIds(new ComponentName(c, PhoneWidget.class))) {
            render(c, manager, id, false);
        }
    }

    private static void render(Context c, AppWidgetManager manager, int id, boolean advance) {
        Reading[] rows = Session.exists(c) ? PhoneMonitor.get(c) : null;
        String key = String.valueOf(id);
        int saved = pages(c).getInt(key, 0);
        int count = pageCount(rows);
        int page = saved >= count ? 0 : saved;
        if (advance) page = (page + 1) % count;
        if (saved != page) pages(c).edit().putInt(key, page).apply();
        manager.updateAppWidget(id, views(c, rows, PhoneMonitor.loading,
                !TextUtils.isEmpty(PhoneMonitor.message), System.currentTimeMillis(), page, id));
    }

    private static int pageCount(Reading[] rows) {
        return rows == null ? 1 : Math.max(1, (rows.length + 1) / 2);
    }

    static RemoteViews views(Context c) {
        return views(c, Session.exists(c) ? PhoneMonitor.get(c) : null,
                PhoneMonitor.loading, !TextUtils.isEmpty(PhoneMonitor.message), System.currentTimeMillis());
    }

    // A null snapshot is signed out. Never substitute the watch demo for a missing account.
    static RemoteViews views(Context c, Reading[] rows, boolean loading, boolean notice, long now) {
        return views(c, rows, loading, notice, now, 0, AppWidgetManager.INVALID_APPWIDGET_ID);
    }

    static RemoteViews views(Context c, Reading[] rows, boolean loading, boolean notice, long now,
                             int page, int id) {
        RemoteViews panel = new RemoteViews(c.getPackageName(), R.layout.widget_panel);
        PendingIntent tap = PendingIntent.getActivity(c, 0, open(c),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        panel.setOnClickPendingIntent(R.id.widget_root, tap);
        Locale locale = c.getResources().getConfiguration().getLocales().get(0);
        int count = pageCount(rows);
        page = Math.max(0, Math.min(page, count - 1));
        panel.setViewVisibility(R.id.widget_next, count > 1 ? View.VISIBLE : View.GONE);
        if (count > 1) {
            Intent next = new Intent(c, PhoneWidget.class).setAction(NEXT)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            panel.setOnClickPendingIntent(R.id.widget_next, PendingIntent.getBroadcast(c, id, next,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            panel.setTextViewText(R.id.widget_next, c.getString(R.string.widget_page, page + 1, count));
            panel.setContentDescription(R.id.widget_next, c.getString(R.string.widget_next, page + 1, count));
        }
        long latest = 0;
        for (int i = 0; i < 2; i++) {
            int index = page * 2 + i;
            Reading r = rows != null && index < rows.length ? rows[index] : null;
            boolean empty = rows != null && rows.length == 0;
            boolean placeholder = (rows == null || empty) && i == 0;
            panel.setViewVisibility(SLOT[i], r != null || placeholder ? View.VISIBLE : View.GONE);
            panel.setImageViewResource(ICON[i], r != null ? PrinterIcons.resource(r.model)
                    : R.drawable.printer_default);
            panel.setTextViewText(NAME[i], r != null ? r.name : c.getString(R.string.brand));
            if (r != null) latest = Math.max(latest, r.at);
            boolean current = r != null && r.at > 0 && !r.old(now);
            int state = current ? stateLabel(r.state) :
                    r != null && r.at > 0 ? R.string.widget_old : R.string.widget_unknown;
            panel.setTextViewText(STATE[i], rows == null ? "" : c.getString(state));
            panel.setTextColor(STATE[i], stateColor(state));
            String time = current ? finish(c, r, now, locale) : "";
            panel.setTextViewText(TIME[i], time);
            panel.setViewVisibility(TIME[i], time.isEmpty() ? View.GONE : View.VISIBLE);
            Integer percent = current ? r.progress : null;
            boolean valid = percent != null && percent >= 0 && percent <= 100;
            panel.setViewVisibility(BAR[i], valid ? View.VISIBLE : View.GONE);
            panel.setTextViewText(PERCENT[i], valid
                    ? NumberFormat.getPercentInstance(locale).format(percent / 100.0) : "");
            if (valid) panel.setProgressBar(BAR[i], 100, percent, false);
        }
        String footer;
        if (rows == null) {
            footer = c.getString(R.string.widget_sign_in);
        } else {
            String status = loading ? c.getString(R.string.widget_loading)
                    : notice ? c.getString(R.string.widget_notice) : "";
            if (latest > 0) {
                String stamp = DateFormat.getTimeFormat(c).format(new Date(latest));
                if (!sameDay(latest, now, locale)) {
                    stamp = DateFormat.getDateFormat(c).format(new Date(latest)) + " " + stamp;
                }
                footer = c.getString(R.string.widget_read, stamp);
                if (!status.isEmpty()) footer = c.getString(R.string.widget_with_status, footer, status);
            } else {
                footer = status.isEmpty() ? c.getString(R.string.widget_waiting) : status;
            }
        }
        panel.setViewVisibility(R.id.widget_divider, rows == null || rows.length <= 2 * page + 1
                ? View.GONE : View.VISIBLE);
        panel.setTextViewText(R.id.widget_read, footer);
        return panel;
    }

    private static boolean sameDay(long a, long b, Locale locale) {
        Calendar first = Calendar.getInstance(locale);
        Calendar second = Calendar.getInstance(locale);
        first.setTimeInMillis(a);
        second.setTimeInMillis(b);
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private static String finish(Context c, Reading r, long now, Locale locale) {
        if (!"printing".equals(r.state) || r.minutes == null) return "";
        boolean hour24=DateFormat.is24HourFormat(c);
        return r.finishTime(now,locale,hour24).isEmpty()
                ? c.getString(R.string.widget_finishing) : r.sub(now,locale,hour24);
    }

    private static int stateLabel(String state) {
        switch (state) {
            case "printing": return R.string.widget_printing;
            case "paused": return R.string.widget_paused;
            case "finished": return R.string.widget_finished;
            case "idle": return R.string.widget_idle;
            case "offline": return R.string.widget_offline;
            case "failed": return R.string.widget_failed;
            default: return R.string.widget_unknown;
        }
    }

    private static int stateColor(int id) {
        if (id == R.string.widget_printing || id == R.string.widget_finished) return 0xff53df95;
        if (id == R.string.widget_paused || id == R.string.widget_old) return 0xffffc360;
        if (id == R.string.widget_failed) return 0xffff8181;
        return 0xffbbc6c0;
    }
}
