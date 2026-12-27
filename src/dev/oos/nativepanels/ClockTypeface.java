package dev.oos.nativepanels;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.widget.TextView;

final class ClockTypeface {
  private static volatile Typeface statusClock, expandedClock;
  private static volatile String statusSource = "pending", expandedSource = "pending";

  private ClockTypeface() {}

  static boolean apply(TextView clock) {
    return apply(clock, false);
  }

  private static boolean apply(TextView clock, boolean expanded) {
    Typeface face = resolve(clock.getContext(), expanded);
    if (face == null || face.equals(clock.getTypeface())) return false;
    clock.setTypeface(face);
    return true;
  }

  static boolean applyQs(TextView clock) {
    return applyWithTracking(clock, true);
  }

  static boolean applyQsCompact(TextView clock) {
    return applyWithTracking(clock, false);
  }

  private static boolean applyWithTracking(TextView clock, boolean expanded) {
    boolean changed = apply(clock, expanded);
    if (clock.getLetterSpacing() != .01f) {
      clock.setLetterSpacing(.01f);
      changed = true;
    }
    return changed;
  }

  static String report() { return "small=" + statusSource + " expanded=" + expandedSource; }

  private static Typeface resolve(Context context, boolean expanded) {
    Typeface loaded = expanded ? expandedClock : statusClock;
    if (loaded != null) return loaded;
    try {
      // Small clocks use stronger strokes; the accepted expanded face is kept
      // in its own asset and cache. Real fonts preserve native width measurement.
      Resources module = context.getPackageManager().getResourcesForApplication(BuildConfig.APPLICATION_ID);
      loaded = module.getFont(expanded ? R.font.battery_clock : R.font.battery_clock_status);
      if (expanded) {
        expandedClock = loaded;
        expandedSource = "battery_clock.otf BatteryGlyph medium";
      } else {
        statusClock = loaded;
        statusSource = "battery_clock_status.otf BatteryGlyph strong";
      }
      return loaded;
    } catch (PackageManager.NameNotFoundException | Resources.NotFoundException unavailable) {
      String error = "unavailable: " + unavailable.getClass().getSimpleName();
      if (expanded) expandedSource = error; else statusSource = error;
      return null;
    }
  }
}
