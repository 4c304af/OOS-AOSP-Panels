package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBinder;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ScreenshotSettingsTest {
  @After public void resetIdentity() { ShadowBinder.reset(); }

  @Test public void systemScreenshotIdentityIsRequiredAndCannotBeBorrowed() {
    Context context = RuntimeEnvironment.getApplication();
    assertFalse(ScreenshotSettingsProvider.allowedCaller(context, 10421));
    install("com.oplus.screenshot", 10421, ApplicationInfo.FLAG_SYSTEM);
    assertTrue(ScreenshotSettingsProvider.allowedCaller(context, 10421));
    Shadows.shadowOf(context.getPackageManager()).setPackagesForUid(10422, "com.oplus.screenshot");
    assertFalse(ScreenshotSettingsProvider.allowedCaller(context, 10422));
    install("com.oplus.screenshot", 10421, 0);
    assertFalse(ScreenshotSettingsProvider.allowedCaller(context, 10421));
    install("com.example.screenshot", 10422, ApplicationInfo.FLAG_SYSTEM);
    assertFalse(ScreenshotSettingsProvider.allowedCaller(context, 10422));
  }

  @Test public void screenshotAppCanReadOnlyItsSwitchAndCannotWriteSettings() {
    Context context = RuntimeEnvironment.getApplication();
    install("com.oplus.screenshot", 10421, ApplicationInfo.FLAG_SYSTEM);
    ScreenshotSettingsProvider provider = Robolectric.setupContentProvider(ScreenshotSettingsProvider.class);
    ShadowBinder.setCallingUid(10421);
    String key = CombinedQsSettings.AOSP_SCREENSHOT_MENU;
    Bundle attempted = new Bundle();
    attempted.putBoolean(key, true);
    assertFalse(provider.call(key, null, attempted).getBoolean(key));
    assertFalse(CombinedQsSettings.enabled(context, key));
    assertTrue(CombinedQsSettings.setEnabled(context, key, true));
    assertTrue(provider.call(key, null, null).getBoolean(key));
    assertThrows(IllegalArgumentException.class,
        () -> provider.call(CombinedQsSettings.AOSP_LOCKSCREEN_NOTIFICATIONS, null, null));
    assertThrows(UnsupportedOperationException.class,
        () -> provider.update(CombinedQsSettings.SCREENSHOT_URI, new android.content.ContentValues(), null, null));
    ShadowBinder.setCallingUid(10422);
    assertThrows(SecurityException.class, () -> provider.call(key, null, null));
  }

  private static void install(String name, int uid, int flags) {
    PackageInfo info = new PackageInfo();
    info.packageName = name;
    info.applicationInfo = new ApplicationInfo();
    info.applicationInfo.packageName = name;
    info.applicationInfo.uid = uid;
    info.applicationInfo.flags = flags;
    Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(info);
  }
}
