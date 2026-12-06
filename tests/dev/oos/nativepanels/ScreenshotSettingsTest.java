package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.database.ContentObserver;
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

  @Test public void changingScreenshotSelectionNotifiesTheWarmupHostWithoutUnrelatedChanges() {
    Context context = RuntimeEnvironment.getApplication();
    int[] changed = {0};
    ContentObserver observer = new ContentObserver(null) {
      @Override public void onChange(boolean selfChange) { changed[0]++; }
    };
    context.getContentResolver().registerContentObserver(CombinedQsSettings.SCREENSHOT_URI, false, observer);
    try {
      assertTrue(CombinedQsSettings.setEnabled(context, CombinedQsSettings.AOSP_SCREENSHOT_MENU, true));
      assertEquals(1, changed[0]);
      assertTrue(CombinedQsSettings.setEnabled(context, CombinedQsSettings.AOSP_LOCKSCREEN_NOTIFICATIONS, true));
      assertEquals(1, changed[0]);
      assertTrue(CombinedQsSettings.setEnabled(context, CombinedQsSettings.AOSP_SCREENSHOT_MENU, false));
      assertEquals(2, changed[0]);
    } finally { context.getContentResolver().unregisterContentObserver(observer); }
  }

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

  @Test public void installedPhotosCanReadOnlyTheScreenshotSwitchAndItsUidCannotBeBorrowed() {
    Context context = RuntimeEnvironment.getApplication();
    String photos = "com.google.android.apps.photos";
    install(photos, 10423, 0);
    assertTrue(ScreenshotSettingsProvider.allowedCaller(context, 10423));
    Shadows.shadowOf(context.getPackageManager()).setPackagesForUid(10424, photos);
    assertFalse(ScreenshotSettingsProvider.allowedCaller(context, 10424));
    ScreenshotSettingsProvider provider = Robolectric.setupContentProvider(ScreenshotSettingsProvider.class);
    ShadowBinder.setCallingUid(10423);
    String key = CombinedQsSettings.AOSP_SCREENSHOT_MENU;
    CombinedQsSettings.setEnabled(context, key, true);
    assertTrue(provider.call(key, null, null).getBoolean(key));
    Bundle attempted = new Bundle();
    attempted.putBoolean(key, false);
    assertTrue(provider.call(key, null, attempted).getBoolean(key));
    assertThrows(IllegalArgumentException.class,
        () -> provider.call(CombinedQsSettings.HEADER_DATE_ENGLISH, null, null));
    assertThrows(UnsupportedOperationException.class,
        () -> provider.query(CombinedQsSettings.SCREENSHOT_URI, null, null, null, null));
    assertThrows(UnsupportedOperationException.class,
        () -> provider.insert(CombinedQsSettings.SCREENSHOT_URI, new android.content.ContentValues()));
    assertThrows(UnsupportedOperationException.class,
        () -> provider.delete(CombinedQsSettings.SCREENSHOT_URI, null, null));
    assertThrows(UnsupportedOperationException.class,
        () -> provider.update(CombinedQsSettings.SCREENSHOT_URI, new android.content.ContentValues(), null, null));
    assertTrue(CombinedQsSettings.enabled(context, key));
  }

  @Test public void photosVisibilityUsesOnlyOneExactReadGrantAndFailsWithoutTheApp() {
    Context context = RuntimeEnvironment.getApplication();
    java.util.List<String> recipients = new java.util.ArrayList<>();
    java.util.List<Uri> uris = new java.util.ArrayList<>();
    java.util.List<Integer> flags = new java.util.ArrayList<>();
    Context grantContext = new ContextWrapper(context) {
      @Override public void grantUriPermission(String target, Uri uri, int mode) {
        recipients.add(target); uris.add(uri); flags.add(mode);
      }
    };
    ScreenshotSettingsProvider.makeVisibleToPhotos(grantContext);
    assertTrue(recipients.isEmpty());
    install("com.google.android.apps.photos", 10423, 0);
    ScreenshotSettingsProvider.makeVisibleToPhotos(grantContext);
    assertEquals(java.util.List.of("com.google.android.apps.photos"), recipients);
    assertEquals(java.util.List.of(CombinedQsSettings.SCREENSHOT_URI), uris);
    assertEquals(java.util.List.of(Intent.FLAG_GRANT_READ_URI_PERMISSION), flags);
    Context denied = new ContextWrapper(context) {
      @Override public void grantUriPermission(String target, Uri uri, int mode) {
        throw new SecurityException("visibility unavailable");
      }
    };
    ScreenshotSettingsProvider.makeVisibleToPhotos(denied);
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
