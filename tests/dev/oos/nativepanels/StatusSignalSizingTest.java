package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StatusSignalSizingTest {
  @Test public void phonesKeepTwelveSpEvenWhenBothNativeSignalDimensionsAreFifteenSp() {
    NativeDimensions resources = new NativeDimensions(599);
    View signal = new View(context(resources));
    assertEquals(30f, resources.getDimension(NativeDimensions.WIFI_SIZE), 0f);
    assertEquals(30f, resources.getDimension(NativeDimensions.MOBILE_SIZE), 0f);
    for (int orientation : new int[]{Configuration.ORIENTATION_PORTRAIT, Configuration.ORIENTATION_LANDSCAPE}) {
      resources.getConfiguration().orientation = orientation;
      assertEquals(24, StatusIconMetrics.signalHeight(signal, false));
      assertEquals(24, StatusIconMetrics.signalHeight(signal, true));
    }
    assertEquals(0, resources.dimensionLookups);
  }

  @Test public void tabletsUseTheMatchingNativeDimensionAndFallBackWhenItIsUnavailable() {
    NativeDimensions resources = new NativeDimensions(600);
    View signal = new View(context(resources));
    assertEquals(30, StatusIconMetrics.signalHeight(signal, false));
    assertEquals(30, StatusIconMetrics.signalHeight(signal, true));
    resources.mobileSp = 17f;
    assertEquals(34, StatusIconMetrics.signalHeight(signal, true));
    assertEquals(30, StatusIconMetrics.signalHeight(signal, false));
    resources.missing = true;
    assertEquals(24, StatusIconMetrics.signalHeight(signal, false));
    resources.missing = false;
    resources.brokenIdentifier = true;
    assertEquals(24, StatusIconMetrics.signalHeight(signal, true));
    resources.brokenIdentifier = false;
    resources.brokenDimension = true;
    assertEquals(24, StatusIconMetrics.signalHeight(signal, true));
    resources.brokenDimension = false;
    for (float invalid : new float[]{0f, -1f, Float.NaN, Float.POSITIVE_INFINITY}) {
      resources.mobileSp = invalid;
      assertEquals(24, StatusIconMetrics.signalHeight(signal, true));
    }
  }

  @Test public void configurationChangesRebuildBothSignalsWithoutLosingTheirArtworkOrLevel() {
    for (boolean mobile : new boolean[]{false, true}) {
      NativeDimensions resources = new NativeDimensions(411);
      Context context = context(resources);
      FrameLayout root = new FrameLayout(context);
      LinearLayout group = new LinearLayout(context);
      group.setId(mobile ? NativeDimensions.MOBILE_GROUP : NativeDimensions.WIFI_GROUP);
      root.addView(group, new FrameLayout.LayoutParams(-2, -2));
      TextView type = new TextView(context);
      type.setText("5G");
      type.setId(NativeDimensions.MOBILE_TYPE);
      if (mobile) group.addView(type, new LinearLayout.LayoutParams(-2, -2));
      ImageView signal = new ImageView(context);
      signal.setId(mobile ? NativeDimensions.MOBILE_SIGNAL : NativeDimensions.WIFI_SIGNAL);
      group.addView(signal, new LinearLayout.LayoutParams(-2, 99));
      ColorDrawable artwork = new ColorDrawable(0xffabcdef);
      signal.setImageDrawable(StatusIconMetrics.signal(signal, artwork, 17f / 12f,
          StatusIconMetrics.signalHeight(signal, mobile)));
      signal.getDrawable().setLevel(15);

      resources.getConfiguration().orientation = Configuration.ORIENTATION_LANDSCAPE;
      assertRefreshed(root, signal, artwork, mobile, 24);
      resources.getConfiguration().smallestScreenWidthDp = 600;
      assertRefreshed(root, signal, artwork, mobile, 30);
      resources.getDisplayMetrics().density = 3f;
      resources.getDisplayMetrics().scaledDensity = 3f;
      resources.getDisplayMetrics().densityDpi = 480;
      resources.getConfiguration().densityDpi = 480;
      assertRefreshed(root, signal, artwork, mobile, 45);
      resources.getConfiguration().smallestScreenWidthDp = 411;
      assertRefreshed(root, signal, artwork, mobile, 36);
      assertEquals("5G", type.getText().toString());
    }
  }

  private static void assertRefreshed(View root, ImageView signal, ColorDrawable artwork,
      boolean mobile, int height) {
    StatusIconMetrics.configuration(root, mobile);
    var drawable = (StatusIconMetrics.NativeIconDrawable)signal.getDrawable();
    assertSame(artwork, drawable.getDrawable());
    assertEquals(15, drawable.getLevel());
    assertEquals(height, drawable.getIntrinsicHeight());
    assertEquals(Math.round(height * 17f / 12f), drawable.getIntrinsicWidth());
    assertEquals(height, signal.getLayoutParams().height);
  }

  private static Context context(Resources resources) {
    return new ContextWrapper(RuntimeEnvironment.getApplication()) {
      @Override public Resources getResources() { return resources; }
    };
  }

  private static final class NativeDimensions extends Resources {
    static final int WIFI_SIZE = 0x7f135001, MOBILE_SIZE = 0x7f135002;
    static final int WIFI_SIGNAL = 0x7f135003, MOBILE_SIGNAL = 0x7f135004;
    static final int WIFI_GROUP = 0x7f135005, MOBILE_GROUP = 0x7f135006, MOBILE_TYPE = 0x7f135007;
    int dimensionLookups;
    float mobileSp = 15f;
    boolean missing, brokenIdentifier, brokenDimension;

    NativeDimensions(int smallestWidth) {
      super(RuntimeEnvironment.getApplication().getAssets(), metrics(), configuration(smallestWidth));
    }

    @Override public int getIdentifier(String name, String type, String packageName) {
      if (Protocol.TARGET.equals(packageName)) {
        if ("dimen".equals(type)) {
          dimensionLookups++;
          if (brokenIdentifier) throw new Resources.NotFoundException("missing native dimensions");
          if (missing) return 0;
          if ("status_bar_wifi_signal_size".equals(name)) return WIFI_SIZE;
          if ("status_bar_mobile_signal_size".equals(name)) return MOBILE_SIZE;
        } else if ("id".equals(type)) {
          return switch (name) {
            case "wifi_signal" -> WIFI_SIGNAL;
            case "mobile_signal" -> MOBILE_SIGNAL;
            case "wifi_group" -> WIFI_GROUP;
            case "mobile_group" -> MOBILE_GROUP;
            case "mobile_type_text" -> MOBILE_TYPE;
            default -> 0;
          };
        }
      }
      return super.getIdentifier(name, type, packageName);
    }

    @Override public float getDimension(int id) {
      if (id == WIFI_SIZE || id == MOBILE_SIZE) {
        if (brokenDimension) throw new Resources.NotFoundException("broken native dimension");
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
            id == WIFI_SIZE ? 15f : mobileSp, getDisplayMetrics());
      }
      return super.getDimension(id);
    }

    private static DisplayMetrics metrics() {
      DisplayMetrics result = new DisplayMetrics();
      result.setToDefaults();
      result.density = result.scaledDensity = 2f;
      result.densityDpi = 320;
      return result;
    }

    private static Configuration configuration(int smallestWidth) {
      Configuration result = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
      result.smallestScreenWidthDp = smallestWidth;
      result.densityDpi = 320;
      result.fontScale = 1f;
      return result;
    }
  }
}
