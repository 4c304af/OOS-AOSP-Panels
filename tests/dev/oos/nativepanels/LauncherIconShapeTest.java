package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.view.View;
import android.widget.RadioButton;
import androidx.appcompat.app.AlertDialog;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LauncherIconShapeTest {
  private final Context app = RuntimeEnvironment.getApplication();

  private static Bitmap render(Drawable drawable) {
    Bitmap output = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
    drawable.setBounds(0, 0, 100, 100);
    drawable.draw(new Canvas(output));
    return output;
  }

  @Test public void presetsHaveDistinctMasksAndNoSystemOverride() {
    assertNull(LauncherIconShape.SYSTEM.mask());
    assertEquals(LauncherIconShape.SYSTEM, LauncherIconShape.parse("future"));
    assertEquals(LauncherIconShape.SYSTEM, LauncherIconShape.read(app));
    assertEquals(LauncherIconShape.values().length, app.getResources().getStringArray(R.array.launcher_shapes).length);
    List<Bitmap> previous = new ArrayList<>();
    AdaptiveIconDrawable original = new AdaptiveIconDrawable(new ColorDrawable(Color.RED), new ColorDrawable(Color.BLUE));
    for (LauncherIconShape shape : LauncherIconShape.values()) {
      if (shape == LauncherIconShape.SYSTEM) continue;
      Bitmap output = render(LauncherIconMask.apply(original, shape.mask()));
      assertEquals(shape.name(), Color.BLUE, output.getPixel(50, 50));
      assertEquals(shape.name(), shape == LauncherIconShape.SQUARE ? 255 : 0, Color.alpha(output.getPixel(0, 0)));
      for (Bitmap other : previous) assertFalse(shape.name(), other.sameAs(output));
      previous.add(output);
    }
    assertTrue(original.getBounds().isEmpty());
  }

  public static class IconConfig {
    final Path shared = LauncherIconShape.SQUARE.mask();
  }

  public static class LocalIcon extends AdaptiveIconDrawable {
    final IconConfig config;
    Path raw;
    Path scaled;

    public LocalIcon(Drawable background, Drawable foreground, IconConfig config) {
      super(background, foreground);
      this.config = config;
      raw = config.shared;
      scaled = new Path(raw);
    }

    @Override public Path getIconMask() { return raw; }
  }

  @Test public void nativeLauncherGetsItsOwnDrawableWithoutChangingTheSharedMask() {
    IconConfig config = new IconConfig();
    LocalIcon original = new LocalIcon(new ColorDrawable(Color.RED), null, config);
    LocalIcon shaped = (LocalIcon) LauncherIconMask.apply(original, LauncherIconShape.CIRCLE.mask());
    assertNotSame(original, shaped);
    assertNotSame(original.getBackground(), shaped.getBackground());
    assertSame(config, shaped.config);
    assertSame(config.shared, original.getIconMask());
    assertTrue(original.getIconMask().isRect(new RectF()));
    assertFalse(shaped.getIconMask().isRect(new RectF()));
  }

  private interface Next { Object invoke(Object[] args) throws Throwable; }

  private XposedInterface.Chain chain(Object arg, Next next) {
    return (XposedInterface.Chain) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[]{XposedInterface.Chain.class}, (proxy, method, args) -> switch (method.getName()) {
          case "getArg" -> arg;
          case "getArgs" -> List.of(arg, 100, 100, false);
          case "proceed" -> next.invoke(args == null ? null : (Object[]) args[0]);
          default -> throw new AssertionError(method);
        });
  }

  @Test public void onlyAdaptiveActivityIconsInsideTheLoadAreReplaced() throws Throwable {
    LauncherIconSource source = new LauncherIconSource(app.getCacheDir());
    ComponentName component = new ComponentName("sample", "Main");
    Drawable flat = new ColorDrawable(Color.GREEN);
    Drawable adaptive = new AdaptiveIconDrawable(flat, null);
    var render = chain(adaptive, args -> args == null ? adaptive : args[0]);
    var load = chain(component, args -> source.renderIcon(render));
    assertSame(adaptive, source.loadIcon(load, app, Process.myUserHandle(), component, null));
    source.setShape(LauncherIconShape.CIRCLE);
    assertNotSame(adaptive, source.loadIcon(load, app, Process.myUserHandle(), component, null));
    assertSame(adaptive, source.renderIcon(render));
    var other = chain(component, args -> source.renderIcon(chain(flat, params -> params == null ? flat : params[0])));
    assertSame(flat, source.loadIcon(other, app, Process.myUserHandle(), component, null));
    source.setShape(LauncherIconShape.SYSTEM);
    assertSame(adaptive, source.loadIcon(load, app, Process.myUserHandle(), component, null));
  }

  private static AlertDialog picker(MainActivity activity) {
    View row = activity.getWindow().getDecorView().findViewWithTag(CombinedQsSettings.LAUNCHER_SHAPE);
    assertTrue(row.isEnabled());
    row.performClick();
    return (AlertDialog)ShadowDialog.getLatestDialog();
  }

  private static void assertSelection(AlertDialog dialog, LauncherIconShape selected) {
    assertTrue(dialog.isShowing());
    assertEquals(selected == LauncherIconShape.SYSTEM, dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isSelected());
    String[] labels = dialog.getContext().getResources().getStringArray(R.array.launcher_shapes);
    for (LauncherIconShape shape : LauncherIconShape.values()) {
      if (shape == LauncherIconShape.SYSTEM) continue;
      RadioButton choice = dialog.getWindow().getDecorView().findViewWithTag(shape);
      assertEquals(labels[shape.ordinal()], choice.getContentDescription());
      assertEquals(shape == selected, choice.isChecked());
    }
  }

  @Test public void pickerWorksWithoutPaletteRefreshAndRestoresSystem() {
    try (var screen = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      for (LauncherIconShape shape : List.of(LauncherIconShape.SQUIRCLE, LauncherIconShape.SYSTEM)) {
        LauncherIconShape previous = LauncherIconShape.read(app);
        AlertDialog dialog = picker(screen.get());
        assertSelection(dialog, previous);
        if (shape == LauncherIconShape.SYSTEM) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        else dialog.getWindow().getDecorView().findViewWithTag(shape).performClick();
        assertSelection(dialog, shape);
        assertEquals(previous, LauncherIconShape.read(app));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
        assertEquals(shape, LauncherIconShape.read(app));
        assertFalse(CombinedQsSettings.enabled(app, CombinedQsSettings.LAUNCHER_ICONS));
        assertEquals(shape == LauncherIconShape.SYSTEM,
            ((PanelApplication) app).launcherScope().state() == OptionalSettingsScope.State.OFF);
      }
    }
  }

  @Test public void cancelAndDismissDiscardAllPendingSelections() {
    try (var screen = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      AlertDialog dialog = picker(screen.get());
      for (LauncherIconShape shape : LauncherIconShape.values()) {
        if (shape == LauncherIconShape.SYSTEM) continue;
        dialog.getWindow().getDecorView().findViewWithTag(shape).performClick();
        assertSelection(dialog, shape);
      }
      dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      ShadowLooper.idleMainLooper();
      assertFalse(dialog.isShowing());
      dialog = picker(screen.get());
      assertSelection(dialog, LauncherIconShape.SYSTEM);
      dialog.getWindow().getDecorView().findViewWithTag(LauncherIconShape.ARCH).performClick();
      dialog.cancel();
      ShadowLooper.idleMainLooper();
      assertEquals(LauncherIconShape.SYSTEM, LauncherIconShape.read(app));
      assertEquals(OptionalSettingsScope.State.OFF, ((PanelApplication)app).launcherScope().state());
    }
  }

  @Test public void rotationKeepsOnlyThePendingChoiceUntilSaved() {
    try (var screen = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      picker(screen.get()).getWindow().getDecorView().findViewWithTag(LauncherIconShape.COOKIE_7).performClick();
      screen.recreate();
      ShadowLooper.idleMainLooper();
      AlertDialog restored = (AlertDialog)ShadowDialog.getLatestDialog();
      assertSelection(restored, LauncherIconShape.COOKIE_7);
      assertEquals(LauncherIconShape.SYSTEM, LauncherIconShape.read(app));
      restored.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      ShadowLooper.idleMainLooper();
      assertEquals(LauncherIconShape.COOKIE_7, LauncherIconShape.read(app));
    }
  }
}
