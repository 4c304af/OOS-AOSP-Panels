package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.widget.Button;
import android.widget.TextView;
import one.dot.couiexpressive.hooks.systemui.NotificationHook;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "notnight")
public class NotificationFooterColorsTest {
  private final Context app = RuntimeEnvironment.getApplication();
  private final NotificationHook hook = new NotificationHook();

  @Test public void readsSelectedTonesAndOpacityFromTheLiveHeaderWithoutCheckingVersion() throws Exception {
    TextView label = new TextView(app);
    assertNull(NotificationFooterColors.findSource(label));
    label.addTextChangedListener(hook.new HeaderWatcher());
    Object source = NotificationFooterColors.findSource(label);
    assertSame(hook, source);
    var light = NotificationFooterColors.resolve(app, source);
    assertEquals(app.getColor(android.R.color.system_accent2_100), light.color());
    assertEquals(155, light.alpha());
    Configuration config = new Configuration(app.getResources().getConfiguration());
    config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
    Context night = app.createConfigurationContext(config);
    var dark = NotificationFooterColors.resolve(night, source);
    assertEquals(night.getColor(android.R.color.system_accent3_800), dark.color());
    assertEquals(210, dark.alpha());
    hook.notificationDarkMonetColor = "system_neutral1_700";
    assertEquals(night.getColor(android.R.color.system_neutral1_700),
        NotificationFooterColors.resolve(night, source).color());
    hook.enableCustomNotificationMonetBackground = false;
    assertEquals(night.getColor(android.R.color.system_surface_container_dark),
        NotificationFooterColors.resolve(night, source).color());
  }

  @Test public void missingOrIncompatibleSourceAndIncompleteFooterLeaveNativeStyleAlone() {
    assertNull(NotificationFooterColors.resolve(app, null));
    assertNull(NotificationFooterColors.resolve(app, new Object()));
    hook.notificationLightMonetColor = "system_nonexistent_tone";
    assertNull(NotificationFooterColors.resolve(app, hook));
    Button button = new Button(app);
    ColorDrawable original = new ColorDrawable(Color.RED);
    button.setBackground(original);
    assertFalse(NotificationFooterColors.tint(null, button));
    assertFalse(NotificationFooterColors.tint(NotificationFooterColors.resolve(app, new NotificationHook()),
        button, null, button));
    assertSame(original, button.getBackground());
    assertEquals(Color.RED, original.getColor());
    assertNull(original.getColorFilter());
  }

  @Test public void onlyBackgroundsOfAllThreeActionsAreTinted() {
    Button[] buttons = {new Button(app), new Button(app), new Button(app)};
    for (Button button : buttons) {
      button.setTextColor(Color.GREEN);
      button.setBackground(new ColorDrawable(Color.RED));
    }
    var tint = NotificationFooterColors.resolve(app, hook);
    assertTrue(NotificationFooterColors.tint(tint, buttons));
    for (Button button : buttons) {
      assertEquals(155, button.getBackground().getAlpha());
      assertTrue(button.getBackground().getColorFilter() instanceof PorterDuffColorFilter);
      assertEquals(Color.GREEN, button.getCurrentTextColor());
    }
  }
}
