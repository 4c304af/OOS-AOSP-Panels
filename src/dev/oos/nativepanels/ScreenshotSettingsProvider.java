package dev.oos.nativepanels;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/** Screenshot hosts can read only the screenshot feature switch. */
public final class ScreenshotSettingsProvider extends ContentProvider {
  @Override public boolean onCreate() {
    makeVisibleToPhotos(getContext());
    return true;
  }

  static void makeVisibleToPhotos(Context context) {
    try {
      context.getPackageManager().getApplicationInfo(PhotosEditorQuality.PACKAGE, 0);
      // Photos cannot declare queries for third-party modules. A precise read URI
      // grant establishes provider visibility; call() still checks the UID and key.
      context.grantUriPermission(PhotosEditorQuality.PACKAGE, CombinedQsSettings.SCREENSHOT_URI,
          Intent.FLAG_GRANT_READ_URI_PERMISSION);
    } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) { }
  }

  static boolean allowedCaller(Context context, int uid) {
    if (uid == context.getApplicationInfo().uid) return true;
    PackageManager packages = context.getPackageManager();
    String[] names = packages.getPackagesForUid(uid);
    if (names == null) return false;
    for (String name : names) {
      boolean photos = PhotosEditorQuality.PACKAGE.equals(name);
      if (!photos && !"com.oplus.screenshot".equals(name) && !"com.android.systemui".equals(name)) continue;
      try {
        ApplicationInfo app = packages.getApplicationInfo(name, 0);
        if (app.uid == uid && (photos || (app.flags
            & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0)) return true;
      } catch (PackageManager.NameNotFoundException unavailable) { }
    }
    return false;
  }

  @Override public Bundle call(String method, String arg, Bundle extras) {
    if (!allowedCaller(getContext(), Binder.getCallingUid()))
      throw new SecurityException("Only screenshot hosts may read this switch");
    if (!CombinedQsSettings.AOSP_SCREENSHOT_MENU.equals(method))
      throw new IllegalArgumentException("Unknown screenshot setting");
    Bundle result = new Bundle();
    result.putBoolean(method, CombinedQsSettings.enabled(getContext(), method));
    return result;
  }

  @Override public String getType(Uri uri) { return null; }
  @Override public Cursor query(Uri uri, String[] projection, String selection,
      String[] args, String sortOrder) { throw new UnsupportedOperationException(); }
  @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
    throw new UnsupportedOperationException();
  }
  @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
