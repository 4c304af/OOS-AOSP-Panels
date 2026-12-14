package dev.oos.nativepanels;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

final class CombinedQsSettings {
  static final String AUTHORITY = "dev.oos.nativepanels.combinedqs";
  static final String QUERY = "combined_qs_enabled";
  // Preserve the status bar switch across upgrades from 0.6.19.
  static final String HOME_BATTERY = "native_status_icons";
  static final String ANDROID_17_STATUS_BAR = "android_17_status_bar";
  static final String HEADER_DATE_ENGLISH = "header_date_english";
  static final String AOSP_SCREENSHOT_MENU = "aosp_screenshot_menu";
  static final String AOSP_LOCKSCREEN_NOTIFICATIONS = "aosp_lockscreen_notifications";
  static final String AOSP_CREDENTIAL_BOUNCER = "aosp_credential_bouncer";
  static final String AOSP_PIN_AUTO_CONFIRM = "aosp_pin_auto_confirm";
  static final String PERMISSION_DIALOG = "native_permission_dialog";
  static final String BLUETOOTH_DETAILS = "native_bluetooth_details";
  static final String ABOUT_PHONE = "about_phone_m3e";
  static final String LAUNCHER_ICONS = "launcher_monet_icons";
  static boolean standalone(String key) {
    return HOME_BATTERY.equals(key) || ANDROID_17_STATUS_BAR.equals(key) || HEADER_DATE_ENGLISH.equals(key)
        || AOSP_SCREENSHOT_MENU.equals(key) || AOSP_LOCKSCREEN_NOTIFICATIONS.equals(key)
        || AOSP_CREDENTIAL_BOUNCER.equals(key) || AOSP_PIN_AUTO_CONFIRM.equals(key)
        || PERMISSION_DIALOG.equals(key)
        || BLUETOOTH_DETAILS.equals(key) || ABOUT_PHONE.equals(key) || LAUNCHER_ICONS.equals(key);
  }

  static final Uri URI = Uri.parse("content://" + AUTHORITY);
  static final Uri SCREENSHOT_URI = Uri.parse("content://dev.oos.nativepanels.screenshot");
  static final Uri LAUNCHER_URI = Uri.parse("content://dev.oos.nativepanels.launchericons");

  private static SharedPreferences settings(Context context) {
    return context.createDeviceProtectedStorageContext()
        .getSharedPreferences("shade", Context.MODE_PRIVATE);
  }

  static boolean enabled(Context context) {
    return enabled(context, QUERY);
  }

  static boolean enabled(Context context, String key) {
    return settings(context).getBoolean(key, false);
  }

  static boolean setEnabled(Context context, String key, boolean enabled) {
    // Persist before a host process starts or creates its next dialog.
    boolean saved = settings(context).edit().putBoolean(key, enabled).commit();
    if (saved && LAUNCHER_ICONS.equals(key)) {
      context.getContentResolver().notifyChange(LAUNCHER_URI, null);
    }
    if (saved && AOSP_SCREENSHOT_MENU.equals(key)) {
      context.getContentResolver().notifyChange(SCREENSHOT_URI, null);
    }
    return saved;
  }

  private CombinedQsSettings() {}
}
