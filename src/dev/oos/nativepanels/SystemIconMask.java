package dev.oos.nativepanels;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Path;
import java.util.Map;

/** Android's config_icon_mask is a closed path in a 100 x 100 viewport. */
final class SystemIconMask {
  static final String RESOURCE = "android:string/config_icon_mask";

  static LauncherIconShape selection(Map<String, ?> values) {
    if (!Boolean.TRUE.equals(values.get(CombinedQsSettings.SYSTEM_ICON_MASK))) return LauncherIconShape.SYSTEM;
    return LauncherIconShape.parse(values.get(CombinedQsSettings.LAUNCHER_SHAPE));
  }

  // Use the same preset as the launcher. No path data or overlay identifiers come from IPC.
  static String pathData(LauncherIconShape shape) {
    Path path = shape.mask();
    if (path == null) return null;
    float[] points = path.approximate(.06f);
    StringBuilder svg = new StringBuilder();
    for (int i = 0; i < points.length; i += 3) {
      svg.append(i == 0 ? 'M' : 'L').append(coordinate(points[i + 1])).append(',')
          .append(coordinate(points[i + 2]));
    }
    return svg.append('Z').toString();
  }

  private static float coordinate(float value) {
    return Math.round(value * 10000f / LauncherIconShape.SIZE) / 100f;
  }

  static boolean matches(Context context, String expected) {
    if (expected == null) return false;
    Resources res = context.getResources();
    try {
      int id = res.getIdentifier("config_icon_mask", "string", "android");
      return id != 0 && expected.equals(res.getString(id));
    } catch (Resources.NotFoundException unavailable) {
      return false;
    }
  }

  private SystemIconMask() {}
}
