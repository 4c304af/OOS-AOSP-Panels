package dev.oos.nativepanels;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.Resources;
import android.os.BatteryManager;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "ja-rJP")
public class QsBatteryEstimateTest {
  private final Context app = RuntimeEnvironment.getApplication();
  private final TextView label = new TextView(app);
  private final Intent discharge = new Intent(Intent.ACTION_BATTERY_CHANGED)
      .putExtra(BatteryManager.EXTRA_PLUGGED, 0)
      .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING);

  @Test public void ignoresDelayedResultsAfterCollapseDisableOrConnectionToPower() {
    var pending = new ArrayDeque<Runnable>();
    var estimate = new QsBatteryEstimate(label, pending::add, () -> "18:45 まで");
    estimate.battery(discharge);
    estimate.expanded(true);
    assertTrue(pending.isEmpty());
    estimate.expanded(false);
    estimate.enabled(true);
    assertTrue(pending.isEmpty());
    estimate.expanded(true);
    for (int i = 0; i < 200; i++) estimate.expanded(true);
    assertEquals(1, pending.size());
    estimate.expanded(false);
    estimate.expanded(true);
    pending.remove().run();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(View.GONE, label.getVisibility());
    pending.remove().run();
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(View.VISIBLE, label.getVisibility());
    assertEquals("18:45 まで", label.getText().toString());
    estimate.battery(new Intent(discharge).putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB));
    assertEquals(View.GONE, label.getVisibility());
    estimate.battery(new Intent(discharge).putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL));
    estimate.battery(new Intent(discharge).putExtra(BatteryManager.EXTRA_PRESENT, false));
    assertTrue(pending.isEmpty());
    estimate.battery(discharge);
    estimate.enabled(false);
    pending.remove().run();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2));
    assertTrue(pending.isEmpty());
    assertEquals(View.GONE, label.getVisibility());
  }

  @Test public void missingOrDeniedEstimatesNeverLeaveStaleLabels() {
    var count = new AtomicInteger();
    var estimate = new QsBatteryEstimate(label, Runnable::run, () -> switch (count.getAndIncrement()) {
      case 0 -> "Until 12:15";
      case 1 -> null;
      default -> throw new SecurityException();
    });
    estimate.enabled(true);
    estimate.expanded(true);
    estimate.battery(discharge);
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(View.VISIBLE, label.getVisibility());
    for (int i = 0; i < 2; i++) {
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1));
      assertEquals(View.GONE, label.getVisibility());
    }
    assertEquals(3, count.get());
    estimate.expanded(false);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2));
    assertEquals(3, count.get());
  }

  @Test public void onlyTheExpandedHeaderRequestsDataAndTheSettingTakesEffectLive() throws Exception {
    try (TestSystemUiReceiver system = new TestSystemUiReceiver()) {
      system.selectCombinedQs();
      system.runtime.graph = null; // The estimate needs no clock or media dependency graph.
      ShadeLayout layout = system.runtime.combinedQs.layout;
      FrameLayout frame = new FrameLayout(app);
      ShadeDecor decor = new ShadeDecor(frame, layout, system.runtime);
      Reflect.field(ShadeLayout.class, "decor").set(layout, new java.lang.ref.WeakReference<>(decor));
      decor.install();
      var estimate = (QsBatteryEstimate) Reflect.get(decor, "estimate");
      var command = new Intent().putExtra("command", "set").putExtra("feature", Protocol.QS_BATTERY_ESTIMATE);
      try {
        decor.setOpen(true, false);
        decor.onViewAttachedToWindow(frame);
        estimate.battery(discharge);
        assertEquals("off", estimate.status());
        assertEquals(1, system.runtime.handleCommand(command.putExtra("enabled", true)).code());
        decor.positionHeader(Float.NaN, 0);
        assertEquals("idle", estimate.status());
        decor.expansion(1f);
        decor.positionHeader(Float.NaN, 0);
        assertEquals("pending", estimate.status());
        decor.expansion(0f);
        decor.positionHeader(Float.NaN, 0);
        assertEquals("idle", estimate.status());
        decor.setOpen(true, true);
        decor.positionHeader(1f, 0);
        assertEquals("idle", estimate.status());
        assertEquals(1, system.runtime.handleCommand(command.putExtra("enabled", false)).code());
        assertEquals("off", estimate.status());
      } finally {
        decor.onViewDetachedFromWindow(frame);
        decor.dispose();
      }
    }
  }

  @Test public void usesSystemUiTimeAndDurationTemplatesOnlyWithUsablePredictions() {
    Resources base = app.getResources();
    Resources res = new Resources(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration()) {
      @Override public int getIdentifier(String name, String type, String pkg) {
        assertEquals(Protocol.TARGET, pkg);
        assertEquals("string", type);
        return switch (name) {
          case "power_discharge_by_only_short" -> 1;
          case "power_remaining_duration_only_short" -> 2;
          default -> throw new AssertionError(name);
        };
      }
      @Override public String getString(int id, Object... args) {
        return (id == 1 ? "by " : "remaining ") + args[0];
      }
    };
    Context context = new ContextWrapper(app) {
      @Override public Resources getResources() { return res; }
    };
    assertNull(QsBatteryEstimate.format(context, Duration.ZERO, 0));
    assertNull(QsBatteryEstimate.format(context, Duration.ofMillis(-1), 0));
    assertNull(QsBatteryEstimate.format(context, null, 0));
    assertNull(QsBatteryEstimate.format(app, Duration.ofHours(1), 0));
    assertEquals("by " + android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(900000)),
        QsBatteryEstimate.format(context, Duration.ofMinutes(9), 0));
    assertTrue(QsBatteryEstimate.format(context, Duration.ofHours(24), 0).startsWith("by "));
    assertTrue(QsBatteryEstimate.format(context, Duration.ofHours(26), 0).startsWith("remaining "));
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void longEstimateYieldsToDateAndIconsAndReturnsWhenSpaceAllows() {
    ShadeDecor decor = new ShadeDecor(new FrameLayout(app), null, null);
    decor.install();
    FrameLayout host = decor.createHeaderHost(app);
    LinearLayout row = (LinearLayout) host.getChildAt(0);
    TextView date = (TextView) row.getChildAt(1);
    LinearLayout details = (LinearLayout) row.getChildAt(2);
    TextView estimate = (TextView) row.getChildAt(3);
    assertEquals(date.getTextSize(), estimate.getTextSize(), 0f);
    assertEquals(date.getTypeface(), estimate.getTypeface());
    assertEquals(date.getLetterSpacing(), estimate.getLetterSpacing(), 0f);
    decor.sizeEstimate(39);
    assertEquals(42f, estimate.getTextSize(), .01f);
    decor.sizeEstimate(0);
    assertEquals(date.getTextSize(), estimate.getTextSize(), 0f);
    details.addView(new View(app), 96, 22);
    date.setText("12月27日(日)");
    estimate.setText("18:45 まで");
    estimate.setVisibility(View.VISIBLE);
    decor.expansion(1f);
    View indicator = new View(app);
    details.addView(indicator, 720, 22);
    int[] widths = {960, 960, 960, 240, 960};
    for (int i = 0; i < widths.length; i++) {
      int width = widths[i];
      boolean occupied = i == 1;
      indicator.setVisibility(occupied ? View.VISIBLE : View.GONE);
      host.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(decor.expandedHeight(), View.MeasureSpec.EXACTLY));
      host.layout(0, 0, width, decor.expandedHeight());
      assertEquals(width == 960 && !occupied, estimate.getWidth() > 0);
      assertTrue(details.getWidth() >= 96);
      if (width == 960 && !occupied) assertEquals(0, date.getLayout().getEllipsisCount(0));
    }
    decor.dispose();
  }
}
