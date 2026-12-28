package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcel;
import android.view.ContextThemeWrapper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BluetoothDetailsHookTest {
  private static Intent selected() {
    Bundle args = new Bundle();
    args.putString("device_address", "01:23:45:67:89:AB");
    return new Intent("com.android.settings.BLUETOOTH_DEVICE_DETAIL_SETTINGS")
        .putExtra(OosSettingsIntents.FRAGMENT_ARGS, args);
  }

  @Test public void nativeExportedDevicePageAcceptsTheSelectedAddressAfterParceling() {
    Intent intent = selected();
    Parcel parcel = Parcel.obtain();
    try {
      intent.writeToParcel(parcel, 0);
      parcel.setDataPosition(0);
      Intent restored = Intent.CREATOR.createFromParcel(parcel);
      assertTrue(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY, restored));
      assertEquals("01:23:45:67:89:AB", restored.getBundleExtra(OosSettingsIntents.FRAGMENT_ARGS)
          .getString("device_address"));
    } finally { parcel.recycle(); }
  }

  @Test public void internalSubSettingsRequiresExactDeviceFragment() {
    Intent intent = selected();
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.SUB_SETTINGS, intent));
    intent.putExtra(BluetoothDetailsHook.SHOW_FRAGMENT, BluetoothDetailsHook.FRAGMENT);
    assertTrue(BluetoothDetailsHook.eligible(BluetoothDetailsHook.SUB_SETTINGS, intent));
    intent.putExtra(BluetoothDetailsHook.SHOW_FRAGMENT,
        "com.android.settings.bluetooth.BluetoothDeviceMoreSettingsFragment");
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.SUB_SETTINGS, intent));
  }

  @Test public void explicitDeviceActivityCannotUseAConflictingOrMalformedFragment() {
    for (String fragment : new String[]{"", "com.android.settings.wifi.WifiSettings", null}) {
      Intent intent = selected().putExtra(BluetoothDetailsHook.SHOW_FRAGMENT, fragment);
      assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY, intent));
    }
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY,
        selected().putExtra(BluetoothDetailsHook.SHOW_FRAGMENT, 42)));
  }

  @Test public void aBluetoothIntentDoesNotChangeOtherSettingsActivities() {
    Intent intent = selected().putExtra(BluetoothDetailsHook.SHOW_FRAGMENT, BluetoothDetailsHook.FRAGMENT);
    for (String activity : new String[]{"com.android.settings.SettingsActivity",
        "com.android.settings.Settings$BluetoothSettingsActivity",
        "com.android.settings.Settings$PreviouslyConnectedDeviceActivity",
        "com.example.SubSettings", null}) {
      assertFalse(BluetoothDetailsHook.eligible(activity, intent));
    }
  }

  @Test public void missingOrInvalidSelectionKeepsTheOriginalPage() {
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY, null));
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY, new Intent()));
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY,
        new Intent().putExtra("device_address", "01:23:45:67:89:AB")));
    for (String address : new String[]{null, "", "01:23:45:67:89", "01:23:45:67:89:XY"}) {
      Intent intent = selected();
      intent.getBundleExtra(OosSettingsIntents.FRAGMENT_ARGS).putString("device_address", address);
      assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY, intent));
    }
    assertFalse(BluetoothDetailsHook.eligible(BluetoothDetailsHook.ACTIVITY,
        new Intent().putExtra(OosSettingsIntents.FRAGMENT_ARGS, "not a bundle")));
  }

  @Test public void themedPreferenceContextsResolveOnlyTheirOwnActivity() {
    try (var first = Robolectric.buildActivity(Activity.class).setup();
         var second = Robolectric.buildActivity(Activity.class).setup()) {
      Context wrapped = new ContextWrapper(new ContextThemeWrapper(first.get(), android.R.style.Theme_Material));
      assertSame(first.get(), BluetoothDetailsHook.activity(wrapped));
      assertSame(second.get(), BluetoothDetailsHook.activity(new ContextWrapper(second.get())));
      assertNull(BluetoothDetailsHook.activity(RuntimeEnvironment.getApplication()));
      assertNull(BluetoothDetailsHook.activity(null));
    }
  }

  @Test public void brokenContextWrappersCannotLoopTheThemeLookup() {
    class Loop extends ContextWrapper {
      Context next;
      Loop() { super(null); }
      @Override public Context getBaseContext() { return next; }
    }
    Loop one = new Loop(), two = new Loop();
    one.next = one;
    assertNull(BluetoothDetailsHook.activity(one));
    one.next = two; two.next = one;
    assertNull(BluetoothDetailsHook.activity(one));
  }

  @Test public void nativeSpacingIsLimitedToTheOwnedDeviceFragmentAndEndsWithOwnership() throws Exception {
    BluetoothDetailsHook hook = new BluetoothDetailsHook(null, getClass().getClassLoader());
    var field = BluetoothDetailsHook.class.getDeclaredField("owned");
    field.setAccessible(true);
    @SuppressWarnings("unchecked")
    var owned = (java.util.Map<Activity, Integer>)field.get(hook);
    try (var first = Robolectric.buildActivity(Activity.class).setup();
         var second = Robolectric.buildActivity(Activity.class).setup()) {
      Context wrapped = new ContextThemeWrapper(first.get(), android.R.style.Theme_Material);
      assertFalse(hook.nativePreferenceSpacing(BluetoothDetailsHook.FRAGMENT, wrapped));
      owned.put(first.get(), 1);
      assertTrue(hook.nativePreferenceSpacing(BluetoothDetailsHook.FRAGMENT, wrapped));
      // The common OOS getter is shared by every settings screen. Neither another
      // fragment in this Activity nor another Activity may acquire our spacing.
      assertFalse(hook.nativePreferenceSpacing("com.android.settings.wifi.WifiSettings", wrapped));
      assertFalse(hook.nativePreferenceSpacing(BluetoothDetailsHook.FRAGMENT, second.get()));
      assertFalse(hook.nativePreferenceSpacing(BluetoothDetailsHook.FRAGMENT, RuntimeEnvironment.getApplication()));
      owned.remove(first.get());
      assertFalse(hook.nativePreferenceSpacing(BluetoothDetailsHook.FRAGMENT, wrapped));
    }
  }

  private static final class ResponsiveActionButtonLayout extends android.widget.LinearLayout {
    ResponsiveActionButtonLayout(Context context) { super(context); }
  }

  @Test public void compactDetailsHidesDuplicateEmptyHeaderIconEmptySummaryAndSpacer() {
    Context app = RuntimeEnvironment.getApplication();
    android.widget.LinearLayout list = new android.widget.LinearLayout(app);

    android.widget.LinearLayout header = new android.widget.LinearLayout(app);
    header.setOrientation(android.widget.LinearLayout.VERTICAL);
    header.setPadding(16, 24, 16, 16);
    android.widget.ImageView primaryIcon = new android.widget.ImageView(app);
    primaryIcon.setId(42);
    primaryIcon.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xff6750a4));
    header.addView(primaryIcon, new android.widget.LinearLayout.LayoutParams(72, 72));
    android.widget.FrameLayout titleRow = new android.widget.FrameLayout(app);
    android.widget.LinearLayout.LayoutParams titleLp = new android.widget.LinearLayout.LayoutParams(-1, -2);
    titleLp.topMargin = 16;
    header.addView(titleRow, titleLp);
    android.widget.TextView summary = new android.widget.TextView(app);
    summary.setText("");
    header.addView(summary);
    android.widget.ImageView duplicateEmptyIcon = new android.widget.ImageView(app);
    duplicateEmptyIcon.setId(42);
    header.addView(duplicateEmptyIcon, new android.widget.LinearLayout.LayoutParams(72, 72));
    BluetoothDetailsHook.compactEntityHeader(header, 4, 6, 60);

    assertEquals(4, header.getPaddingTop());
    assertEquals(4, header.getPaddingBottom());
    assertEquals(60, primaryIcon.getLayoutParams().width);
    assertEquals(6, titleLp.topMargin);
    assertEquals(android.view.View.GONE, summary.getVisibility());
    assertEquals(android.view.View.GONE, duplicateEmptyIcon.getVisibility());

    android.widget.Space spacer = new android.widget.Space(app);
    list.addView(spacer, new android.widget.LinearLayout.LayoutParams(-1, 16));
    ResponsiveActionButtonLayout buttons = new ResponsiveActionButtonLayout(app);
    buttons.setPadding(8, 12, 8, 12);
    android.widget.LinearLayout.LayoutParams btnLp = new android.widget.LinearLayout.LayoutParams(-1, -2);
    btnLp.topMargin = 16;
    btnLp.bottomMargin = 16;
    list.addView(buttons, btnLp);
    BluetoothDetailsHook.compactDetailsList(list);

    assertEquals(0, spacer.getLayoutParams().height);
    assertEquals(4, btnLp.topMargin);
    assertEquals(8, btnLp.bottomMargin);
    assertEquals(0, buttons.getPaddingTop());
    assertEquals(0, buttons.getPaddingBottom());
  }
}
