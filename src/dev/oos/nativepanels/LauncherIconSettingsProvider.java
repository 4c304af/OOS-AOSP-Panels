package dev.oos.nativepanels;

import android.os.Bundle;

public final class LauncherIconSettingsProvider extends OptionalHostSettingsProvider {
  public LauncherIconSettingsProvider() {
    super(LauncherIconRefresh.PACKAGE, CombinedQsSettings.LAUNCHER_ICONS);
  }

  @Override public Bundle call(String method, String arg, Bundle extras) {
    Bundle result = super.call(method, arg, extras);
    result.putString(CombinedQsSettings.LAUNCHER_SHAPE, LauncherIconShape.read(getContext()).name());
    return result;
  }
}
