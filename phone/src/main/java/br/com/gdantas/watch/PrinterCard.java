package br.com.gdantas.watch;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.text.NumberFormat;
import java.util.Locale;

/** Phone-only presentation of a single monitor sample. */
final class PrinterCard {
    static void show(View card, Reading row, long now) {
        Context c = card.getContext();
        Locale locale = c.getResources().getConfiguration().getLocales().get(0);
        boolean hour24 = DateFormat.is24HourFormat(c);
        ((ImageView)card.findViewById(R.id.printer_image)).setImageResource(PrinterIcons.resource(row.model));
        ((TextView)card.findViewById(R.id.printer_name)).setText(row.name);
        TextView state = card.findViewById(R.id.printer_state);
        TextView time = card.findViewById(R.id.printer_time);
        boolean fresh = row.at > 0 && !row.old(now);
        boolean printing = fresh && "printing".equals(row.state);
        String finish = row.finishTime(now, locale, hour24);
        String label = row.label(now, locale);
        if (!fresh) label = c.getString(row.at > 0 ? R.string.phone_stale : R.string.phone_no_reading);
        else if (printing && row.minutes != null && !finish.isEmpty()) label = c.getString(R.string.widget_printing);
        // When a countdown has ended, sub() falls back to the reading time already shown below.
        boolean showEta = printing && (!finish.isEmpty() || row.minutes == null);
        TextView eta = card.findViewById(R.id.printer_eta);
        eta.setVisibility(showEta ? View.VISIBLE : View.GONE);
        eta.setText(!finish.isEmpty() ? c.getString(R.string.phone_end, finish) : showEta ? row.sub(now, locale, hour24) : "");
        int accent = 0xffbcc5c0;
        if (fresh) {
            switch (row.state) {
                case "printing": case "finished": accent = 0xff4be395; break;
                case "paused": accent = 0xffffc487; break;
                case "failed": accent = 0xffff9d93; break;
            }
        }
        state.setText(label);
        state.setTextColor(accent);
        time.setVisibility(row.at > 0 ? View.VISIBLE : View.GONE);
        if (row.at > 0) {
            String stamp = now >= row.at && now - row.at < 3600000L || DateUtils.isToday(row.at)
                    ? Reading.clock(row.at, locale, hour24)
                    : DateUtils.formatDateTime(c, row.at, DateUtils.FORMAT_NUMERIC_DATE | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME);
            time.setText(c.getString(R.string.phone_last, stamp));
        } else time.setText("");

        ProgressBar bar = card.findViewById(R.id.printer_progress);
        TextView percent = card.findViewById(R.id.printer_percent);
        boolean known = fresh && row.progress != null && row.progress >= 0 && row.progress <= 100;
        int visibility = known ? View.VISIBLE : View.GONE;
        card.findViewById(R.id.meter).setVisibility(visibility);
        bar.setVisibility(visibility);
        percent.setVisibility(visibility);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setProgress(known ? row.progress : 0);
        percent.setText(known ? NumberFormat.getPercentInstance(locale).format(row.progress / 100.0) : "");
        colors(card.findViewById(R.id.printer_colors), row, fresh);
    }

    private static void colors(LinearLayout strip, Reading row, boolean fresh) {
        strip.removeAllViews();
        strip.setVisibility(View.GONE);
        if (!fresh || row.colors.length == 0) return;
        Context c = strip.getContext();
        float density = c.getResources().getDisplayMetrics().density;
        // Show the same group of four filament slots as the watch.
        int start = row.active < 0 ? 0 : (row.active / 4) * 4;
        for (int i = start; i < Math.min(start + 4, row.colors.length); i++) {
            boolean active = i == row.active;
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(Color.parseColor(row.colors[i]));
            dot.setStroke(Math.round((active ? 2 : 1) * density), active ? 0xffffffff : 0xff79847d);
            View swatch = new View(c);
            swatch.setBackground(dot);
            swatch.setContentDescription(c.getString(active ? R.string.phone_active_color :
                    R.string.phone_color, row.colors[i]));
            int size = Math.round(18 * density);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(Math.round(6 * density));
            strip.addView(swatch, lp);
        }
        strip.setVisibility(View.VISIBLE);
    }
}
