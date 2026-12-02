package dev.oos.nativepanels;

import android.graphics.Paint;
import android.graphics.Rect;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.widget.TextView;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.GregorianCalendar;
import java.util.Locale;

/** Fits only the compact QS clock's digits to the adjacent date's visible ink. */
final class CompactClockSize {
  // Measuring at a fixed large size avoids pixel rounding and does not feed the
  // previously fitted clock size back into the next fit.
  private static final float REFERENCE_PX = 1300f;

  private CompactClockSize() {}

  static boolean apply(TextView clock, TextView date) {
    return apply(clock, date, date.getTextSize());
  }

  // Expanded dates have a separate size. The small clock always fits the
  // compact date's resolved pixel size, including while the date ticks open.
  static boolean apply(TextView clock, TextView date, float dateSize) {
    if (!(dateSize > 0f) || !Float.isFinite(dateSize)) return false;
    String dateText = date.getText() == null ? "" : date.getText().toString();
    int dateInk = inkHeight(date.getPaint(), dateText);
    if (dateInk <= 0) dateInk = inkHeight(date.getPaint(), representativeDate(date.getTextLocale()));
    int digitInk = inkHeight(clock.getPaint(), digitSample(clock));
    if (dateInk <= 0 || digitInk <= 0) return false;
    // The date already has Android's resolved SP size, including nonlinear font
    // scaling. Fit directly in pixels rather than converting it back through SP.
    float target = dateSize * dateInk / digitInk;
    if (!(target > 0f) || !Float.isFinite(target)
        || Math.abs(clock.getTextSize() - target) < .01f) return false;
    clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
    return true;
  }

  private static int inkHeight(Paint original, String text) {
    if (TextUtils.isEmpty(text)) return 0;
    Paint measure = new Paint(original);
    measure.setTextSize(REFERENCE_PX);
    measure.setHinting(Paint.HINTING_OFF);
    Rect bounds = new Rect();
    measure.getTextBounds(text, 0, text.length(), bounds);
    return bounds.height();
  }

  private static String digitSample(TextView clock) {
    // Measure a complete digit family so minutes and seconds cannot make the
    // clock change size. AM/PM labels, bidi marks and separators are not digits.
    int zero = DecimalFormatSymbols.getInstance(clock.getTextLocale()).getZeroDigit();
    CharSequence time = clock.getText();
    if (time != null) for (int i = 0; i < time.length();) {
      int codePoint = Character.codePointAt(time, i);
      if (Character.isDigit(codePoint)) {
        zero = codePoint - Character.digit(codePoint, 10);
        break;
      }
      i += Character.charCount(codePoint);
    }
    StringBuilder digits = new StringBuilder();
    for (int i = 0; i < 10; i++) digits.appendCodePoint(zero + i);
    return digits.toString();
  }

  private static String representativeDate(Locale locale) {
    // TextClock can be empty before attachment; use a real localized date until
    // its first update supplies the exact text to measure.
    String pattern = DateFormat.getBestDateTimePattern(locale, "MMMEd");
    return new SimpleDateFormat(pattern, locale)
        .format(new GregorianCalendar(2024, GregorianCalendar.NOVEMBER, 27).getTime());
  }
}
