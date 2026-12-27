package dev.oos.nativepanels;

import android.content.Context;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.widget.TextClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Keeps the header date's optional English locale local to this one view. */
final class HeaderDate {
  private static final String ENGLISH_PATTERN = "EEE, MMM d";

  private HeaderDate() {}

  static Locale locale(Context context, boolean english) {
    if (english) return Locale.US;
    var locales = context.getResources().getConfiguration().getLocales();
    return locales.isEmpty() ? Locale.getDefault() : locales.get(0);
  }

  static TextClock create(Context context, boolean english) {
    // Keep the host's theme and live density/font/night configuration. The
    // formatter and text locale below are sufficient to localize this date.
    TextClock date = new DateTextClock(context);
    apply(date, context, english);
    return date;
  }

  /** Call alongside the header's other styling after a system locale change. */
  static void apply(TextClock date, Context context, boolean english) {
    if (date instanceof DateTextClock clock) clock.setEnglish(english);
    Locale selected = locale(context, english);
    date.setTextLocale(selected);
    String pattern = english ? ENGLISH_PATTERN : DateFormat.getBestDateTimePattern(selected, "MMMEd");
    date.setFormat12Hour(pattern);
    date.setFormat24Hour(pattern);
  }

  private static final class DateTextClock extends TextClock {
    private final SimpleDateFormat englishFormat = new SimpleDateFormat(ENGLISH_PATTERN, Locale.US);
    private final Typeface nativeTypeface;
    private final Typeface englishTypeface;
    private boolean english;

    DateTextClock(Context context) {
      super(context);
      nativeTypeface = getTypeface();
      englishTypeface = Typeface.create(nativeTypeface, 500,
          nativeTypeface != null && nativeTypeface.isItalic());
    }

    void setEnglish(boolean enabled) {
      english = enabled;
      setTypeface(enabled ? englishTypeface : nativeTypeface);
    }

    // TextClock's ticker and system observers still drive every update. Its
    // DateFormat.format() uses the process locale for weekday/month symbols,
    // so a localized Context alone cannot make these strings English.
    @Override public void setText(CharSequence text, BufferType type) {
      super.setText(english ? englishDate() : text, type);
    }

    @Override public void setContentDescription(CharSequence description) {
      super.setContentDescription(english ? englishDate() : description);
    }

    private String englishDate() {
      String zone = getTimeZone();
      englishFormat.setTimeZone(zone == null ? TimeZone.getDefault() : TimeZone.getTimeZone(zone));
      return englishFormat.format(new Date(System.currentTimeMillis()));
    }
  }
}
