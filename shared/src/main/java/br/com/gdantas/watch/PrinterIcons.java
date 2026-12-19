package br.com.gdantas.watch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;


/** Shared resource IDs for RemoteViews and raster artwork for the Wear dial. */
public final class PrinterIcons {
    private static final int SIZE = 150;

    private PrinterIcons() {}

    public static int resource(String model) {
        String key = Reading.knownModel(model);
        if (key == null) return R.drawable.printer_default;
        switch (key) {
            case "A1 mini": return R.drawable.mini;
            case "A2L": return R.drawable.a2l;
            case "A1": return R.drawable.printer_a1;
            case "P1P": return R.drawable.printer_p1p;
            case "P1S": return R.drawable.printer_p1s;
            case "P2S": return R.drawable.printer_p2s;
            case "X1":
            case "X1 Carbon":
            case "X1E": return R.drawable.printer_x1;
            case "X2D": return R.drawable.printer_x2d;
            case "H2D Pro":
            case "H2D": return R.drawable.printer_h2d;
            case "H2S": return R.drawable.printer_h2s;
            case "H2C": return R.drawable.printer_h2c;
            default: return R.drawable.printer_default;
        }
    }

    public static Bitmap bitmap(Context c, String model) {
        Drawable art = c.getDrawable(resource(model));
        Bitmap image = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        int w = Math.max(1, art.getIntrinsicWidth());
        int h = Math.max(1, art.getIntrinsicHeight());
        float scale = SIZE / (float) Math.max(w, h);
        int width = Math.round(w * scale), height = Math.round(h * scale);
        int x = (SIZE - width) / 2, y = (SIZE - height) / 2;
        art.setBounds(x, y, x + width, y + height);
        art.draw(new Canvas(image));
        return image;
    }
}
