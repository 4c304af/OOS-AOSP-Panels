package dev.oos.nativepanels;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import io.github.libxposed.api.XposedInterface;

/** Read once at a device-page entry; no background observer or polling is needed. */
final class BluetoothDetailsSettings {
  static final String SETTINGS_PACKAGE = "com.android.settings";
  static final String WIRELESS_PACKAGE = "com.oplus.wirelesssettings";
  static final String AUTHORITY = "dev.oos.nativepanels.bluetoothsettings";
  static final Uri URI = Uri.parse("content://" + AUTHORITY);
  static final String QUERY = CombinedQsSettings.BLUETOOTH_DETAILS;

  static boolean readEnabled(XposedInterface framework, Context caller) {
    Bundle result = HostPreferences.read(HostPreferences.open(framework), caller, URI, QUERY);
    return result != null && result.getBoolean(QUERY, false);
  }

  private BluetoothDetailsSettings() {}
}
