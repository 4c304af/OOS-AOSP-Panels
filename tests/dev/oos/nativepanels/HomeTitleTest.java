package dev.oos.nativepanels;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "ja-rJP-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeTitleTest {
  @Test public void onlyConsecutiveVersionTapsToggleTheJapaneseTitle() {
    checkToggle(822, 0, true);
  }

  @Test @Config(qualifiers = "ja-rJP-w320dp-h720dp-night-xhdpi")
  public void compactJapaneseTitleRestoresTheWordmarkInDarkMode() {
    checkToggle(640, 1, true);
  }

  @Test @Config(qualifiers = "zh-rTW-w320dp-h720dp-night-xhdpi")
  public void wrappedVersionStillTogglesInOtherLanguages() {
    checkToggle(640, 1, false);
  }

  private void checkToggle(int width, int row, boolean japanese) {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      TextView title = heading(controller.get(), width);
      String label = title.getContentDescription().toString();
      Bitmap original = draw(title);
      String version = GitHubUpdates.INSTALLED_LABEL;
      int start = title.getText().toString().indexOf(version);
      Layout layout = title.getLayout();
      assertEquals(row, layout.getLineForOffset(start));
      if (japanese) {
        assertTrue(label.startsWith("しらさぎ"));
        assertWordmark(title, original, row);
        if (row == 0) {
          float gap = layout.getPrimaryHorizontal(start) - layout.getPrimaryHorizontal(start - 1);
          assertEquals(7 * title.getResources().getDisplayMetrics().density, gap, 1f);
        }
      } else {
        assertEquals(0, ((Spanned) title.getText()).getSpans(
            0, start - 1, ForegroundColorSpan.class).length);
      }
      Rect line = new Rect();
      title.getLineBounds(row, line);
      float left = layout.getPrimaryHorizontal(start);
      float x = (left + layout.getPrimaryHorizontal(start + version.length())) / 2;
      float y = line.exactCenterY();
      for (int i = 0; i < 6; i++) tapVersion(title, x, y, HapticFeedbackConstants.CLOCK_TICK);
      ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
      tapVersion(title, x, y, HapticFeedbackConstants.CLOCK_TICK);
      assertTrue(original.sameAs(draw(title)));
      Rect name = new Rect();
      title.getLineBounds(0, name);
      tap(title, 10, name.exactCenterY());
      for (int i = 0; i < 6; i++) tapVersion(title, x, y, HapticFeedbackConstants.CLOCK_TICK);
      assertTrue(original.sameAs(draw(title)));
      tapVersion(title, x, y, HapticFeedbackConstants.CONFIRM);
      Bitmap bird = draw(title);
      assertFalse(original.sameAs(bird));
      assertEquals(label, title.getContentDescription().toString());
      // The version and optional CI badge must stay put and remain visible.
      int l = Math.round(left);
      int w = title.getWidth() - l;
      assertTrue(Bitmap.createBitmap(original, l, line.top, w, line.height()).sameAs(
          Bitmap.createBitmap(bird, l, line.top, w, line.height())));

      controller.recreate();
      title = heading(controller.get(), width);
      assertTrue(bird.sameAs(draw(title)));
      for (int i = 0; i < 6; i++) tapVersion(title, x, y, HapticFeedbackConstants.CLOCK_TICK);
      tapVersion(title, x, y, HapticFeedbackConstants.CONFIRM);
      assertTrue(original.sameAs(draw(title)));
      tap(title, 10, name.exactCenterY());
      assertEquals(HapticFeedbackConstants.CONFIRM, shadowOf(title).lastHapticFeedbackPerformed());
    }
  }

  private static void assertWordmark(TextView title, Bitmap actual, int row) {
    Drawable wordmark = title.getContext().getDrawable(R.drawable.shirasagi_wordmark).mutate();
    wordmark.setTint(title.getCurrentTextColor());
    int width = wordmark.getIntrinsicWidth(), height = wordmark.getIntrinsicHeight();
    Bitmap expected = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    wordmark.setBounds(0, 0, width, height);
    wordmark.draw(new Canvas(expected));
    Rect first = new Rect();
    title.getLineBounds(0, first);
    int top = row == 0 ? (title.getHeight() - height) / 2 : first.top;
    assertTrue(expected.sameAs(Bitmap.createBitmap(actual, 0, top, width, height)));
  }

  private static TextView heading(MainActivity activity, int width) {
    ShadowLooper.idleMainLooper();
    View root = activity.getWindow().getDecorView();
    root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(1782, View.MeasureSpec.EXACTLY));
    root.layout(0, 0, width, 1782);
    return root.findViewWithTag("home_title");
  }

  private static void tapVersion(View view, float x, float y, int feedback) {
    tap(view, x, y);
    assertEquals(feedback, shadowOf(view).lastHapticFeedbackPerformed());
  }

  private static void tap(View view, float x, float y) {
    long time = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent event = MotionEvent.obtain(time, time, action, x, y, 0);
      view.dispatchTouchEvent(event);
      event.recycle();
    }
  }

  private static Bitmap draw(View view) {
    Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
    view.draw(new Canvas(bitmap));
    return bitmap;
  }
}
