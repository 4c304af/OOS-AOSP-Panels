package dev.oos.nativepanels;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

/** In Android 17 Compose, StatusBarIcon and the battery are both 13sp high. StatusBarIcon
 * expects artwork without padding. The OPlus Wi-Fi vector (including MYFC) has transparent rows. */
final class StatusIconSize {
  private final int reference, wifi, mobile;
  private final RectF bounds = new RectF();
  private Configuration configuration;
  private int intrinsic, pixels;
  private float coverage;
  private String source = "native";

  StatusIconSize(Resources res) {
    this(res.getIdentifier("stat_signal_wifi_signal_4_os17", "drawable", Protocol.TARGET),
        res.getIdentifier("wifi_signal", "id", Protocol.TARGET),
        res.getIdentifier("mobile_signal", "id", Protocol.TARGET));
  }

  StatusIconSize(int reference, int wifi, int mobile) {
    this.reference = reference;
    this.wifi = wifi;
    this.mobile = mobile;
  }

  int update(ViewGroup icons) {
    Resources res = icons.getResources();
    try {
      if (!res.getConfiguration().equals(configuration)) {
        configuration = new Configuration(res.getConfiguration());
        intrinsic = 0;
        if (reference != 0) {
          // Resources resolves the active overlay. Measure full strength once per
          // configuration so signal levels, roaming and stacked SIMs never resize the battery.
          Drawable vector = icons.getContext().getDrawable(reference).mutate();
          coverage = coverage(vector);
          intrinsic = vector.getIntrinsicHeight();
        }
      }
      if (intrinsic > 0 && coverage > 0f) {
        float box = height(icons, wifi);
        source = "wifi";
        if (box <= 0) {
          box = height(icons, mobile);
          source = "mobile";
        }
        if (box <= 0) {
          box = intrinsic;
          source = "resource";
        }
        return pixels = Math.round(box * coverage);
      }
    } catch (RuntimeException | LinkageError unsupported) {
      // Keep the SystemUI component's own measurement on an unknown ROM.
    }
    source = "native";
    return pixels = 0;
  }

  int height() { return pixels; }
  String report() { return source + "/" + pixels + "px"; }

  private float height(ViewGroup icons, int id) {
    if (id == 0) return 0;
    for (int i = icons.getChildCount() - 1; i >= 0; i--) {
      View child = icons.getChildAt(i);
      if (child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;
      if (!(child.findViewById(id) instanceof ImageView image)) continue;
      Drawable drawable = image.getDrawable();
      if (drawable == null || drawable.getBounds().isEmpty()) continue;
      float scale = 1f;
      for (View v = image; v != icons; v = (View)v.getParent()) {
        if (v.getVisibility() != View.VISIBLE || v.getHeight() <= 0) {
          scale = 0f;
          break;
        }
        scale *= Math.abs(v.getScaleY());
      }
      if (scale <= 0f) continue;
      bounds.set(drawable.getBounds());
      image.getImageMatrix().mapRect(bounds);
      float height = Math.min(bounds.height(), image.getHeight() - image.getPaddingTop() - image.getPaddingBottom());
      if (height > 0 && height * scale <= icons.getHeight()) return height * scale;
    }
    return 0;
  }

  // Render only the private reference drawable. Never touch the live icon's bounds.
  static float coverage(Drawable vector) {
    final int side = 128;
    Bitmap sample = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
    try {
      vector.setBounds(0, 0, side, side);
      vector.draw(new Canvas(sample));
      int[] data = new int[side * side];
      sample.getPixels(data, 0, side, 0, 0, side, side);
      int first = 0, end = data.length;
      while (first < end && (data[first] >>> 24) < 16) first++;
      while (end > first && (data[end - 1] >>> 24) < 16) end--;
      return first == end ? 0f : ((end - 1) / side - first / side + 1) / (float)side;
    } finally {
      sample.recycle();
    }
  }
}
