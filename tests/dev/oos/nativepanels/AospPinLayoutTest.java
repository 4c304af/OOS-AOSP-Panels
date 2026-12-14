package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "port-mdpi")
public class AospPinLayoutTest {
  @Test public void movesKeyboardAndHeadingInOppositeDirectionsWithoutChangingKeysOrRootAnimation() {
    try (Fixture f = new Fixture()) {
      f.pin.setTranslationY(7);
      f.placement.refresh();
      assertEquals(-64, f.keyboard.getTranslationY(), 0);
      assertEquals(60, f.keyboard.getTranslationY() + f.messages.getTranslationY(), 0);
      assertEquals(7, f.pin.getTranslationY(), 0);
      assertEquals(250, f.key.getWidth()); assertEquals(250, f.key.getHeight());
      assertEquals(1, f.keyboard.getScaleX(), 0); assertEquals(1, f.keyboard.getScaleY(), 0);
      Rect hit = new Rect(); f.keyboard.getHitRect(hit);
      assertEquals(-64, hit.top);
      f.pin.setTranslationY(20); f.placement.refresh();
      assertEquals(20, f.pin.getTranslationY(), 0);
      assertEquals(-64, f.keyboard.getTranslationY(), 0);
    }
  }

  @Test public void repeatedLayoutsNeverAccumulateAndHiddenOrDetachedInputsRestorePresentation() {
    try (Fixture f = new Fixture()) {
      for (int i = 0; i < 10; i++) f.placement.refresh();
      assertEquals(-64, f.keyboard.getTranslationY(), 0);
      assertEquals(124, f.messages.getTranslationY(), 0);
      f.pin.setVisibility(View.GONE); f.placement.refresh();
      assertEquals(0, f.keyboard.getTranslationY(), 0); assertEquals(0, f.messages.getTranslationY(), 0);
      f.pin.setVisibility(View.VISIBLE); f.placement.refresh();
      assertEquals(-64, f.keyboard.getTranslationY(), 0);
      f.placement.onViewDetachedFromWindow(f.pin);
      assertEquals(0, f.keyboard.getTranslationY(), 0); assertEquals(0, f.messages.getTranslationY(), 0);
    }
  }

  @Test public void shortWindowsKeepEntryRowClearOfTheLoweredHeading() {
    try (Fixture f = new Fixture()) {
      f.row.layout(0, 200, 500, 240);
      f.placement.refresh();
      assertEquals(-16, f.keyboard.getTranslationY(), 0);
      float headingBottom = f.messages.getBottom() + f.keyboard.getTranslationY() + f.messages.getTranslationY();
      assertTrue(f.row.getTop() + f.keyboard.getTranslationY() >= headingBottom + 24);
    }
  }

  private static final class Fixture implements AutoCloseable {
    final ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup().visible();
    final FrameLayout pin = new FrameLayout(activity.get()), keyboard = new FrameLayout(activity.get());
    final View messages = new View(activity.get()), row = new View(activity.get()), key = new View(activity.get());
    final AospPinLayout.Placement placement;
    Fixture() {
      activity.get().setContentView(pin); pin.addView(keyboard);
      keyboard.addView(messages); keyboard.addView(row); keyboard.addView(key);
      pin.layout(0, 0, 500, 1000); keyboard.layout(0, 0, 500, 1000);
      messages.layout(0, 0, 500, 100); row.layout(0, 350, 500, 400); key.layout(100, 500, 350, 750);
      placement = new AospPinLayout.Placement(pin, keyboard, messages, row);
      assertTrue(pin.isShown());
    }
    @Override public void close() { placement.onViewDetachedFromWindow(pin); activity.pause().stop().destroy(); }
  }
}
