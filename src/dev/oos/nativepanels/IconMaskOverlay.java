package dev.oos.nativepanels;

import android.content.Context;
import android.os.Process;
import android.os.UserHandle;
import android.util.TypedValue;

/** Runs in the scoped system server. Only manages this module's one fabricated overlay. */
final class IconMaskOverlay {
  static final String NAME = "shirasagi_icon_mask";
  private static final String ANDROID = "android";
  private final Object manager;
  private final Context context;

  IconMaskOverlay(Context context) {
    this.context = context;
    manager = context.getSystemService("overlay");
  }

  void apply(LauncherIconShape shape) throws ReflectiveOperationException {
    if (manager == null) throw new IllegalStateException("OverlayManager unavailable");
    Class<?> idClass = Class.forName("android.content.om.OverlayIdentifier");
    Object id = idClass.getConstructor(String.class, String.class).newInstance(ANDROID, NAME);
    Object info = manager.getClass().getMethod("getOverlayInfo", idClass, UserHandle.class)
        .invoke(manager, id, Process.myUserHandle());
    String path = SystemIconMask.pathData(shape);
    if (path == null && info == null) return;
    if (info != null && SystemIconMask.matches(context, path)
        && Boolean.TRUE.equals(info.getClass().getMethod("isEnabled").invoke(info))) return;

    Class<?> builder = Class.forName("android.content.om.OverlayManagerTransaction$Builder");
    Object transaction = builder.getConstructor().newInstance();
    if (path == null) {
      // Unregistering also disables it. Never write a guessed default over another theme.
      builder.getMethod("unregisterFabricatedOverlay", idClass).invoke(transaction, id);
    } else {
      Class<?> overlay = Class.forName("android.content.om.FabricatedOverlay$Builder");
      Object mask = overlay.getConstructor(String.class, String.class, String.class)
          .newInstance(ANDROID, NAME, ANDROID);
      overlay.getMethod("setResourceValue", String.class, int.class, String.class)
          .invoke(mask, SystemIconMask.RESOURCE, TypedValue.TYPE_STRING, path);
      Object value = overlay.getMethod("build").invoke(mask);
      builder.getMethod("registerFabricatedOverlay", value.getClass()).invoke(transaction, value);
      builder.getMethod("setEnabled", idClass, boolean.class).invoke(transaction, id, true);
    }
    Object changes = builder.getMethod("build").invoke(transaction);
    manager.getClass().getMethod("commit", changes.getClass()).invoke(manager, changes);
  }
}
