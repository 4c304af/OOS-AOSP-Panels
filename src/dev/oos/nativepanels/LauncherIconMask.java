package dev.oos.nativepanels;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Produce a disposable drawable for BitmapUtils. The launcher may reuse the original across loads. */
final class LauncherIconMask {
  private static final String FRAMEWORK_LAYERS = AdaptiveIconDrawable.class.getName() + "$LayerState";

  static Drawable apply(AdaptiveIconDrawable icon, Path mask) {
    try {
      // OPlus can return an ordinary AdaptiveIconDrawable backed by its own ConstantState.
      // Reassembling its children would apply Android's adaptive overscan to legacy artwork.
      Drawable.ConstantState state = icon.getConstantState();
      if (state != null && !FRAMEWORK_LAYERS.equals(state.getClass().getName())) {
        return configuredCopy(icon, state, mask);
      }
      if (state == null && icon.getClass() == AdaptiveIconDrawable.class) return icon;
      Drawable background = copy(icon.getBackground());
      Drawable foreground = copy(icon.getForeground());
      if (background == null && foreground == null) return icon;
      if (icon.getClass() != AdaptiveIconDrawable.class) {
        Drawable local = launcherCopy(icon, background, foreground, mask);
        return local != null ? local : icon;
      }
      return new MaskedLayers(background, foreground, mask);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
      return icon;
    }
  }

  // OplusLayerState.newDrawable() keeps the configured layer sizes and offsets, but gives
  // the copy a private 150-unit source mask. The OEM scales it when BitmapUtils sets bounds.
  private static Drawable configuredCopy(AdaptiveIconDrawable icon, Drawable.ConstantState state, Path mask) {
    if (!(state.newDrawable() instanceof AdaptiveIconDrawable result)
        || result == icon || result.getClass() != icon.getClass()) return icon;
    if (icon.getBackground() != null && result.getBackground() == icon.getBackground()
        || icon.getForeground() != null && result.getForeground() == icon.getForeground()) return icon;
    Path raw = result.getIconMask();
    if (raw == null || raw == icon.getIconMask() || raw != result.getIconMask()) return icon;
    raw.set(mask);
    return result;
  }

  private static Drawable copy(Drawable layer) {
    if (layer == null) return null;
    Drawable.ConstantState state = layer.getConstantState();
    if (state == null) throw new IllegalArgumentException("Layer cannot be copied");
    return state.newDrawable().mutate();
  }

  // In 17.6.4 the local adaptive drawable has a (background, foreground, config) constructor.
  // Its getIconMask exposes the source path. onBoundsChange maps it to the user's icon size.
  // Identify the config by the constructor signature, since both class names are obfuscated.
  private static Drawable launcherCopy(AdaptiveIconDrawable icon, Drawable background,
      Drawable foreground, Path mask) throws ReflectiveOperationException {
    Class<? extends AdaptiveIconDrawable> type = icon.getClass();
    for (var constructor : type.getConstructors()) {
      Class<?>[] args = constructor.getParameterTypes();
      if (args.length != 3 || args[0] != Drawable.class || args[1] != Drawable.class
          || args[2] == Drawable.class || args[2].isPrimitive()) continue;
      for (Field field : type.getDeclaredFields()) {
        if (field.getType() != args[2] || Modifier.isStatic(field.getModifiers())) continue;
        field.setAccessible(true);
        Object config = field.get(icon);
        if (config == null) return null;
        AdaptiveIconDrawable result = (AdaptiveIconDrawable) constructor.newInstance(background, foreground, config);
        Path source = result.getIconMask();
        if (source == null || source != result.getIconMask()) return null;
        // Some themed masks are shared with the config. Never mutate those paths in place.
        for (Field path : type.getDeclaredFields()) {
          if (path.getType() != Path.class || Modifier.isStatic(path.getModifiers())) continue;
          path.setAccessible(true);
          if (path.get(result) == source) {
            path.set(result, new Path(mask));
            return result;
          }
        }
      }
    }
    return null;
  }

  /** Framework adaptive icons have a fixed system mask. Keep the framework's layer insets. */
  private static final class MaskedLayers extends AdaptiveIconDrawable {
    private final Path mask;

    MaskedLayers(Drawable background, Drawable foreground, Path mask) {
      super(background, foreground);
      this.mask = mask;
    }

    @Override public void draw(Canvas canvas) {
      Rect bounds = getBounds();
      if (bounds.isEmpty()) return;
      Matrix scale = new Matrix();
      scale.setScale(bounds.width() / LauncherIconShape.SIZE, bounds.height() / LauncherIconShape.SIZE);
      Path clip = new Path();
      mask.transform(scale, clip);
      int checkpoint = canvas.save();
      try {
        canvas.translate(bounds.left, bounds.top);
        canvas.clipPath(clip);
        if (getBackground() != null) getBackground().draw(canvas);
        if (getForeground() != null) getForeground().draw(canvas);
      } finally {
        canvas.restoreToCount(checkpoint);
      }
    }
  }

  private LauncherIconMask() {}
}
