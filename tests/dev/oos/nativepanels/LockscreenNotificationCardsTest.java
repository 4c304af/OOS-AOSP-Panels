package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LockscreenNotificationCardsTest {
  private LockscreenNotificationCards cards;
  private Row row;
  private Background background;

  @Before public void setUp() throws Exception {
    Context context = RuntimeEnvironment.getApplication();
    row = new Row(context);
    background = new Background(context);
    row.addView(background);
    row.layout(0, 0, 200, 80);
    background.layout(0, 0, 200, 80);
    cards = new LockscreenNotificationCards(null);
    set("enabled", true);
    set("rowType", Row.class);
    for (String name : new String[]{"keyguard", "publicContent", "appearing"})
      set(name, Row.class.getField(name));
    set("headsUp", Row.class.getMethod("isHeadsUpState"));
    set("guts", Row.class.getMethod("areGutsExposed"));
    set("launching", Row.class.getMethod("isExpandAnimationRunning"));
    set("entryAdapter", Row.class.getMethod("getEntryAdapter"));
    set("adapterSbn", Row.class.getMethod("getSbn"));
    set("adapterColorized", Row.class.getMethod("isColorized"));
    set("actualWidth", Background.class.getMethod("getActualWidth"));
    set("actualHeight", Background.class.getMethod("getActualHeight"));
    set("alignedRight", Background.class.getMethod("isAlignedToRight"));
    for (String name : new String[]{"backgroundAnimation", "drawableAlpha", "clipTop", "clipBottom",
        "topOverlap", "bottomOverlap", "bottomRounded", "bottomClips"})
      set(name, Background.class.getField(name));
  }

  @Test public void redactedRowsKeepTheirPublicContentAndNativeUnlockAction() throws Exception {
    row.publicContent = true;
    View privateContent = new View(row.getContext()), publicContent = new View(row.getContext());
    privateContent.setVisibility(View.GONE);
    publicContent.setVisibility(View.VISIBLE);
    row.addView(privateContent);
    row.addView(publicContent);
    int[] unlockRequests = {0};
    row.setOnClickListener(view -> unlockRequests[0]++);
    var original = new ColorDrawable(Color.BLUE);
    background.setBackground(original);

    assertTrue(cards.canDraw(background, row));
    assertTrue(cards.drawBackground(background, row, canvas()));

    assertEquals("A public row must not even consult the private notification's colors", 0, row.entryReads);
    assertTrue(row.keyguard);
    assertTrue(row.publicContent);
    assertEquals(View.GONE, privateContent.getVisibility());
    assertEquals(View.VISIBLE, publicContent.getVisibility());
    assertSame(original, background.getBackground());
    assertTrue(row.performClick());
    assertEquals(1, unlockRequests[0]);
  }

  @Test public void unlockedHeadsUpAndTransientRowsRetainTheNativeRenderer() throws Exception {
    row.publicContent = true;
    assertTrue(cards.canDraw(background, row));
    row.keyguard = false;
    assertFalse(cards.canDraw(background, row));
    row.keyguard = true;
    for (String name : new String[]{"headsUp", "guts", "launching", "appearing"}) {
      Field flag = Row.class.getField(name);
      flag.setBoolean(row, true);
      assertFalse(name, cards.canDraw(background, row));
      flag.setBoolean(row, false);
    }
    background.backgroundAnimation = true;
    assertFalse(cards.canDraw(background, row));
    background.backgroundAnimation = false;
    set("enabled", false);
    assertFalse(cards.canDraw(background, row));
  }

  @Test public void nativeClipRightAlignmentAndDrawableAlphaArePreserved() throws Exception {
    row.publicContent = true;
    background.actualWidth = 120;
    background.right = true;
    background.clipTop = 9;
    background.clipBottom = 11;
    background.drawableAlpha = 128;
    Bitmap bitmap = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bitmap);
    int saveCount = canvas.getSaveCount();

    assertTrue(cards.drawBackground(background, row, canvas));

    assertEquals(128, Color.alpha(bitmap.getPixel(130, 30)));
    assertEquals(0, Color.alpha(bitmap.getPixel(30, 30)));
    assertEquals(0, Color.alpha(bitmap.getPixel(130, 4)));
    assertEquals(0, Color.alpha(bitmap.getPixel(130, 75)));
    assertEquals(saveCount, canvas.getSaveCount());
    assertEquals(120, background.actualWidth);
    assertEquals(9, background.clipTop);
    assertEquals(11, background.clipBottom);
    assertEquals(128, background.drawableAlpha);
  }

  @Test public void colorizedAndCallSurfacesKeepTheirNativeContrastAndActions() throws Exception {
    row.publicContent = false;
    assertTrue(cards.canDraw(background, row));
    row.colorized = true;
    assertFalse(cards.canDraw(background, row));
    row.colorized = false;
    row.notification.category = Notification.CATEGORY_CALL;
    assertFalse(cards.canDraw(background, row));
    row.notification.category = null;
    row.notification.extras.putString(Notification.EXTRA_TEMPLATE, Notification.MediaStyle.class.getName());
    assertFalse(cards.canDraw(background, row));
    row.publicContent = true;
    int reads = row.entryReads;
    assertTrue(cards.canDraw(background, row));
    assertEquals(reads, row.entryReads);
  }

  private Canvas canvas() { return new Canvas(Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888)); }

  private void set(String name, Object value) throws Exception {
    Field field = LockscreenNotificationCards.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(cards, value);
  }

  public static final class Row extends FrameLayout {
    public boolean keyguard = true, publicContent, appearing, headsUp, guts, launching, colorized;
    public int entryReads;
    final Notification notification = new Notification();
    Row(Context context) { super(context); }
    public boolean isHeadsUpState() { return headsUp; }
    public boolean areGutsExposed() { return guts; }
    public boolean isExpandAnimationRunning() { return launching; }
    public Row getEntryAdapter() { entryReads++; return this; }
    public boolean isColorized() { return colorized; }
    public StatusBarNotification getSbn() {
      return new StatusBarNotification("test", "test", 1, null, 1000, 0, 0, notification,
          android.os.Process.myUserHandle(), 0L);
    }
  }

  public static final class Background extends View {
    public boolean backgroundAnimation, bottomRounded = true, bottomClips = true, right;
    public int drawableAlpha = 255, clipTop, clipBottom, topOverlap, bottomOverlap;
    public int actualWidth = 200;
    Background(Context context) { super(context); }
    public int getActualWidth() { return actualWidth; }
    public int getActualHeight() { return 80; }
    public boolean isAlignedToRight() { return right; }
  }
}
