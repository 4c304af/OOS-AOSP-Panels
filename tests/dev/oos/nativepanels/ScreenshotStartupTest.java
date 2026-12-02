package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ScreenshotStartupTest {
  private static final int SCREENSHOT_UID = 10421;
  private Context context;
  private ScreenshotMenu menu;
  private SettingsProvider provider;

  @Before public void setUp() {
    context = RuntimeEnvironment.getApplication();
    menu = new ScreenshotMenu(null);
    installScreenshot(ApplicationInfo.FLAG_SYSTEM);
    provider = new SettingsProvider();
    provider.attachInfo(context, null);
    ShadowContentResolver.registerProviderInternal(CombinedQsSettings.URI.getAuthority(), provider);
  }

  @Test public void aProviderUnavailableDuringUpdateCanRecoverOnTheNextScreenshot() {
    provider.unavailable = true;
    assertFalse(menu.refreshEnabled(context, SCREENSHOT_UID));
    assertEquals(1, provider.calls);
    provider.unavailable = false;
    assertTrue(menu.refreshEnabled(context, SCREENSHOT_UID));
    assertEquals(2, provider.calls);
  }

  @Test public void disablingBetweenPreparationAndCommitIsObservedBeforeCapture() {
    assertTrue(menu.refreshEnabled(context, SCREENSHOT_UID));
    provider.enabled = false;
    assertFalse(menu.refreshEnabled(context, SCREENSHOT_UID));
    provider.enabled = true;
    assertTrue(menu.refreshEnabled(context, SCREENSHOT_UID));
    assertEquals(3, provider.calls);
  }

  @Test public void untrustedBroadcastsCannotStartProviderReadsOrSpoofTheOemIdentity() {
    assertFalse(menu.refreshEnabled(context, -1));
    assertFalse(menu.refreshEnabled(context, SCREENSHOT_UID + 1));
    Shadows.shadowOf(context.getPackageManager()).setPackagesForUid(SCREENSHOT_UID + 1, ScreenshotMenu.PACKAGE);
    assertFalse(menu.refreshEnabled(context, SCREENSHOT_UID + 1));
    installScreenshot(0);
    assertFalse(menu.refreshEnabled(context, SCREENSHOT_UID));
    assertEquals(0, provider.calls);
  }

  @Test public void loadingScreenshotResourcesInSystemUiDoesNotInstallOemServiceHooks() {
    assertFalse(OptionalHostHooks.screenshotProcess(null));
    assertFalse(OptionalHostHooks.screenshotProcess("com.android.systemui"));
    assertFalse(OptionalHostHooks.screenshotProcess("com.android.systemui:screenshot"));
    assertFalse(OptionalHostHooks.screenshotProcess("com.oplus.screenshot.other"));
    assertTrue(OptionalHostHooks.screenshotProcess("com.oplus.screenshot"));
    assertTrue(OptionalHostHooks.screenshotProcess("com.oplus.screenshot:service"));
  }

  private void installScreenshot(int flags) {
    PackageInfo info = new PackageInfo();
    info.packageName = ScreenshotMenu.PACKAGE;
    info.applicationInfo = new ApplicationInfo();
    info.applicationInfo.packageName = info.packageName;
    info.applicationInfo.uid = SCREENSHOT_UID;
    info.applicationInfo.flags = flags;
    Shadows.shadowOf(context.getPackageManager()).installPackage(info);
  }

  private static final class SettingsProvider extends ContentProvider {
    int calls;
    boolean unavailable, enabled = true;
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
      assertEquals(CombinedQsSettings.AOSP_SCREENSHOT_MENU, method);
      calls++;
      if (unavailable) throw new IllegalArgumentException("Unknown authority during package update");
      Bundle values = new Bundle();
      values.putBoolean(method, enabled);
      return values;
    }
    @Override public String getType(Uri uri) { throw new AssertionError(); }
    @Override public Cursor query(Uri uri, String[] columns, String query, String[] args, String sort) { throw new AssertionError(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new AssertionError(); }
    @Override public int update(Uri uri, ContentValues values, String query, String[] args) { throw new AssertionError(); }
    @Override public int delete(Uri uri, String query, String[] args) { throw new AssertionError(); }
  }
}
