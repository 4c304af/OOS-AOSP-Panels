package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CompactClockSizeTest {
  @Test public void digitsMatchTheVisibleDateAndRepeatedFitsDoNotGrow() {
    TextView clock = clock("12:34"), date = text("11月29日周日");
    date.setTextSize(TypedValue.COMPLEX_UNIT_PX, 42f);
    float dateSize = date.getTextSize();
    assertTrue(CompactClockSize.apply(clock, date));
    assertEquals(visibleHeight(date, date.getText().toString()),
        visibleHeight(clock, "0123456789"), .01f);
    float fitted = clock.getTextSize();
    for (int i = 0; i < 20; i++) assertFalse(CompactClockSize.apply(clock, date));
    assertEquals(fitted, clock.getTextSize(), 0f);
    assertEquals(dateSize, date.getTextSize(), 0f);
  }

  @Test public void anEnglishDateAndConfigurationSizeChangesAreMeasuredAgain() {
    TextView clock = clock("12:34"), date = text("11月29日周日");
    CompactClockSize.apply(clock, date);
    date.setTextLocale(Locale.ENGLISH);
    date.setText("Tue, Nov 24");
    CompactClockSize.apply(clock, date);
    assertEquals(visibleHeight(date, "Tue, Nov 24"),
        visibleHeight(clock, "0123456789"), .01f);
    float original = clock.getTextSize();
    // Use an already resolved pixel size, as Android's nonlinear SP converter
    // can produce a different ratio from DisplayMetrics.scaledDensity.
    date.setTextSize(TypedValue.COMPLEX_UNIT_PX, date.getTextSize() * 1.73f);
    assertTrue(CompactClockSize.apply(clock, date));
    assertEquals(original * 1.73f, clock.getTextSize(), .001f);
    assertFalse(CompactClockSize.apply(clock, date));
  }

  @Test public void emptyDateUsesItsLocaleUntilTextClockUpdates() {
    TextView clock = clock("12:34"), date = text("");
    date.setTextLocale(Locale.ENGLISH);
    CompactClockSize.apply(clock, date);
    float initial = clock.getTextSize();
    assertTrue(initial > 0f);
    assertFalse(CompactClockSize.apply(clock, date));
    date.setText("Wed, Nov 27");
    CompactClockSize.apply(clock, date);
    assertEquals(visibleHeight(date, "Wed, Nov 27"),
        visibleHeight(clock, "0123456789"), .01f);
  }

  @Test public void localDigitsIgnoreAmPmSecondsAndRtlDirection() {
    TextView clock = clock("\u200f上午 ١٢:٣٤:٥٦"), date = text("Tue, Nov 24");
    clock.setTextLocale(Locale.forLanguageTag("ar"));
    clock.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    CompactClockSize.apply(clock, date);
    assertEquals(visibleHeight(date, "Tue, Nov 24"),
        visibleHeight(clock, "٠١٢٣٤٥٦٧٨٩"), .01f);
    float fitted = clock.getTextSize();
    clock.setText("٠١:٢٣ PM");
    assertFalse(CompactClockSize.apply(clock, date));
    assertEquals(fitted, clock.getTextSize(), 0f);
    assertEquals(View.LAYOUT_DIRECTION_RTL, clock.getLayoutDirection());
  }

  @Test public void fittingKeepsTypefaceTrackingPaddingLayoutAndClockAction() {
    TextView clock = clock("12:34"), date = text("11月29日周日");
    Typeface face = clock.getTypeface();
    clock.setLetterSpacing(.01f);
    clock.setPadding(3, 5, 7, 11);
    var params = new FrameLayout.LayoutParams(120, 48);
    clock.setLayoutParams(params);
    int[] clicks = {0};
    clock.setOnClickListener(view -> clicks[0]++);
    CompactClockSize.apply(clock, date);
    assertSame(face, clock.getTypeface());
    assertEquals(.01f, clock.getLetterSpacing(), 0f);
    assertEquals(3, clock.getPaddingLeft());
    assertEquals(5, clock.getPaddingTop());
    assertEquals(7, clock.getPaddingRight());
    assertEquals(11, clock.getPaddingBottom());
    assertSame(params, clock.getLayoutParams());
    assertEquals("12:34", clock.getText().toString());
    assertTrue(clock.performClick());
    assertEquals(1, clicks[0]);
  }

  private static TextView clock(String text) {
    TextView view = text(text);
    ClockTypeface.applyQsCompact(view);
    return view;
  }

  private static TextView text(String text) {
    TextView view = new TextView(RuntimeEnvironment.getApplication());
    view.setTextSize(14f);
    view.setText(text);
    return view;
  }

  private static float visibleHeight(TextView view, String text) {
    Paint paint = new Paint(view.getPaint());
    paint.setTextSize(1300f);
    paint.setHinting(Paint.HINTING_OFF);
    Rect bounds = new Rect();
    paint.getTextBounds(text, 0, text.length(), bounds);
    return bounds.height() * view.getTextSize() / 1300f;
  }
}
