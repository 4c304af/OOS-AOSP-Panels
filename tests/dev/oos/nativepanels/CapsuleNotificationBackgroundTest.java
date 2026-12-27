package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CapsuleNotificationBackgroundTest {
  @Test public void nativeClipAndParentAlphaRemainInEffectForTheNewCapsuleSurface() {
    CapsuleNotificationBackground background = new CapsuleNotificationBackground(null, context -> true);
    Bitmap bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bitmap);
    canvas.clipRect(0, 15, 200, 90);
    int layer = canvas.saveLayerAlpha(0, 0, 200, 100, 128);
    int saves = canvas.getSaveCount();
    Rect clip = new Rect(20, 10, 180, 95);

    background.drawSurface(canvas, clip, Color.RED, 255, 16);

    assertEquals(saves, canvas.getSaveCount());
    assertEquals(new Rect(20, 10, 180, 95), clip);
    canvas.restoreToCount(layer);
    assertEquals(128, Color.alpha(bitmap.getPixel(100, 40)));
    assertEquals(0, Color.alpha(bitmap.getPixel(10, 40)));
    assertEquals(0, Color.alpha(bitmap.getPixel(100, 12)));
    assertEquals(0, Color.alpha(bitmap.getPixel(100, 93)));
  }

  @Test public void newCornersAreSixteenPixelsAndDoNotDrawOutsideTheCapsuleBounds() {
    CapsuleNotificationBackground background = new CapsuleNotificationBackground(null, context -> true);
    Bitmap bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
    background.drawSurface(new Canvas(bitmap), new Rect(20, 10, 180, 90), Color.BLUE, 127, 16);
    assertEquals(0, Color.alpha(bitmap.getPixel(20, 10)));
    assertEquals(127, Color.alpha(bitmap.getPixel(40, 15)));
    assertEquals(127, Color.alpha(bitmap.getPixel(100, 50)));
    assertEquals(0, Color.alpha(bitmap.getPixel(180, 50)));
  }
}
