package dev.oos.nativepanels;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.widget.TextClock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
// Make this helper's System.currentTimeMillis() use the same simulated clock
// as the Android TextClock ticker rather than the host JVM's real wall time.
@Config(sdk = 35, qualifiers = "zh-rCN", instrumentedPackages = "dev.oos.nativepanels.HeaderDate")
public class HeaderDateTest {
  private TimeZone originalZone;

  @Before public void useUtc() {
    originalZone = TimeZone.getDefault();
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    SystemClock.setCurrentTimeMillis(Instant.parse("2026-11-29T12:00:00Z").toEpochMilli());
  }

  @After public void restoreZone() {
    TimeZone.setDefault(originalZone);
  }

  @Test public void englishSymbolsAndAccessibilityAreIndependentOfTheChineseSystemLocale() {
    Context context = RuntimeEnvironment.getApplication();
    Locale processLocale = Locale.getDefault();
    Locale systemLocale = context.getResources().getConfiguration().getLocales().get(0);
    String timeFormat = Settings.System.getString(context.getContentResolver(), Settings.System.TIME_12_24);

    TextClock date = HeaderDate.create(context, true);

    assertEquals(Locale.SIMPLIFIED_CHINESE, systemLocale);
    assertSame(context, date.getContext());
    assertEquals(systemLocale, date.getContext().getResources().getConfiguration().getLocales().get(0));
    assertEquals(Locale.US, date.getTextLocale());
    assertEquals("Sun, Nov 29", date.getText().toString());
    assertEquals(date.getText().toString(), date.getContentDescription().toString());
    assertEquals("EEE, MMM d", date.getFormat12Hour());
    assertEquals(date.getFormat12Hour(), date.getFormat24Hour());
    assertNull(date.getTimeZone());
    assertEquals(processLocale, Locale.getDefault());
    assertEquals(systemLocale, context.getResources().getConfiguration().getLocales().get(0));
    assertEquals(timeFormat, Settings.System.getString(context.getContentResolver(), Settings.System.TIME_12_24));
  }

  @Test public void disabledDateUsesTheSystemLocaleAndCanBeRestoredOnTheSameView() {
    Context context = RuntimeEnvironment.getApplication();
    TextClock date = HeaderDate.create(context, false);
    String pattern = DateFormat.getBestDateTimePattern(Locale.SIMPLIFIED_CHINESE, "MMMEd");

    assertSame(context, date.getContext());
    assertEquals(Locale.SIMPLIFIED_CHINESE, HeaderDate.locale(context, false));
    assertEquals(pattern, date.getFormat12Hour());
    assertEquals(pattern, date.getFormat24Hour());
    assertTrue(date.getText().toString().contains("月"));
    String localized = date.getText().toString();

    HeaderDate.apply(date, context, true);
    assertEquals("Sun, Nov 29", date.getText().toString());
    HeaderDate.apply(date, context, false);
    assertEquals(localized, date.getText().toString());
    assertEquals(localized, date.getContentDescription().toString());
    assertEquals(Locale.SIMPLIFIED_CHINESE, date.getTextLocale());
  }

  @Test public void nativeMinuteTickerUpdatesBothTextAndAccessibilityAcrossMidnight() {
    SystemClock.setCurrentTimeMillis(Instant.parse("2026-12-31T23:59:30Z").toEpochMilli());
    try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
      TextClock date = HeaderDate.create(controller.get(), true);
      controller.get().setContentView(date);
      date.onVisibilityAggregated(true);
      assertEquals("Thu, Dec 31", date.getText().toString());

      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));

      assertEquals("Fri, Jan 1", date.getText().toString());
      assertEquals("Fri, Jan 1", date.getContentDescription().toString());
    }
  }

  @Test public void nativeTimezoneAndTimeChangeEventsKeepTheEnglishDateCurrent() {
    try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
      Context context = controller.get();
      TextClock date = HeaderDate.create(context, true);
      controller.get().setContentView(date);
      date.onVisibilityAggregated(true);

      TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"));
      context.sendBroadcast(new Intent(Intent.ACTION_TIMEZONE_CHANGED)
          .putExtra(Intent.EXTRA_TIMEZONE, "Pacific/Kiritimati"));
      shadowOf(Looper.getMainLooper()).idle();
      assertNull(date.getTimeZone());
      assertEquals("Mon, Nov 30", date.getText().toString());

      SystemClock.setCurrentTimeMillis(Instant.parse("2026-11-30T12:00:00Z").toEpochMilli());
      context.sendBroadcast(new Intent(Intent.ACTION_TIME_CHANGED));
      shadowOf(Looper.getMainLooper()).idle();
      assertEquals("Tue, Dec 1", date.getText().toString());
      assertEquals(date.getText().toString(), date.getContentDescription().toString());

      date.setTimeZone("Asia/Shanghai");
      assertEquals("Asia/Shanghai", date.getTimeZone());
      assertEquals("Mon, Nov 30", date.getText().toString());
      assertEquals(date.getText().toString(), date.getContentDescription().toString());
    }
  }

  @Test public void dateDoesNotChangeTheUsers12Or24HourSelectionOrTheNativeTimeClock() {
    Context context = RuntimeEnvironment.getApplication();
    for (String selection : new String[]{"12", "24"}) {
      Settings.System.putString(context.getContentResolver(), Settings.System.TIME_12_24, selection);
      TextClock time = new TextClock(context);
      CharSequence twelve = time.getFormat12Hour(), twentyFour = time.getFormat24Hour();
      HeaderDate.create(context, true);

      assertEquals(selection, Settings.System.getString(context.getContentResolver(), Settings.System.TIME_12_24));
      assertEquals("24".equals(selection), time.is24HourModeEnabled());
      assertEquals(twelve, time.getFormat12Hour());
      assertEquals(twentyFour, time.getFormat24Hour());
    }
  }
}
