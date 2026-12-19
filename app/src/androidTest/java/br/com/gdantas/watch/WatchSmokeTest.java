package br.com.gdantas.watch;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import org.junit.Assume;
import org.junit.Test;

/** Only for a signed-out Wear OS device. No data reset, credentials or Bambu calls. */
public class WatchSmokeTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

    private UiObject2 visible(int label) {
        UiObject2 item=device.wait(Until.findObject(By.pkg(context.getPackageName())
                .text(context.getString(label))),5000);
        assertNotNull(context.getString(label),item);
        return item;
    }

    @Test public void openLoginAndReturn() {
        Assume.assumeTrue(context.getPackageManager().hasSystemFeature("android.hardware.type.watch"));
        Assume.assumeFalse(Session.exists(context));
        context.startActivity(new Intent(context,WatchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        visible(R.string.demo);
        visible(R.string.signin).click();
        visible(R.string.by_phone);
        visible(R.string.by_watch).click();
        visible(R.string.send);
        visible(R.string.existing_code);
        device.pressBack();
        visible(R.string.by_watch);
        device.pressBack();
        visible(R.string.signin);
    }
}
