package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class QsBatteryViewTest {
  private final Context context = RuntimeEnvironment.getApplication();
  private final View artwork = new View(context);
  private final QsBatteryView host = new QsBatteryView(artwork);

  @Test public void chargeAndRotationKeepSignalHeightAndIntrinsicAspect() {
    for (int pixels : new int[]{26, 42, 30, 0}) {
      host.matchHeight(pixels);
      for (int width : new int[]{53, 66}) {
        artwork.setMinimumWidth(width);
        artwork.setMinimumHeight(26);
        host.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        host.layout(0, 0, host.getMeasuredWidth(), host.getMeasuredHeight());
        assertEquals(pixels == 0 ? 26 : pixels, host.getMeasuredHeight());
        assertEquals(artwork.getScaleX(), artwork.getScaleY(), 0f);
        assertEquals(Math.round(width * artwork.getScaleY()), host.getMeasuredWidth());
      }
    }
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void useSignalInkWithoutPaddingAndRespectTheHostScale() {
    Resources original = context.getResources();
    var overlay = new Resources(original.getAssets(), original.getDisplayMetrics(), original.getConfiguration()) {
      @Override public Drawable getDrawable(int id, Theme theme) {
        if (id != 888) return super.getDrawable(id, theme);
        var shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(Color.BLACK);
        shape.setSize(64, 32);
        return new InsetDrawable(shape, 0, 16, 0, 16);
      }
    };
    LinearLayout row = new LinearLayout(new ContextWrapper(context) {
      @Override public Resources getResources() { return overlay; }
    });
    ImageView mobile = new ImageView(context), wifi = new ImageView(context);
    mobile.setId(1);
    wifi.setId(2);
    mobile.setImageDrawable(new ColorDrawable(Color.BLACK));
    wifi.setImageDrawable(new InsetDrawable(new ColorDrawable(Color.BLACK), 0, 8, 0, 8));
    row.addView(mobile, 40, 36);
    row.addView(wifi, 64, 64);
    row.measure(0, 0);
    row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
    StatusIconSize size = new StatusIconSize(888, 2, 1);
    Rect before = new Rect(wifi.getDrawable().getBounds());
    assertEquals(48, size.update(row));
    wifi.setScaleY(.75f);
    assertEquals(36, size.update(row));
    assertEquals(before, wifi.getDrawable().getBounds());
    wifi.setVisibility(View.GONE);
    assertEquals(27, size.update(row));
    mobile.setVisibility(View.GONE);
    assertEquals(48, size.update(row));
    assertEquals(0, new StatusIconSize(0, 2, 1).update(row));
  }
}
