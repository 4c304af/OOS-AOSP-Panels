package dev.oos.nativepanels;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Objects;

/** Use SystemUI's own ripple controller on ROMs with the older Compose player.
 * The geometry and shader settings follow Android 17 QPR2 Media.kt. */
final class MediaRipple implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
  private final ShadeLayout layout;
  private final int[] location = new int[2];
  private Constructor<?> view, controller, config, animation;
  private Method play, ripples, cards, key, sessionKey, colors, primary, argb;
  private Object circle, node, controls;
  private ViewGroup host;
  private View layer;
  private int played;
  private String status = "unavailable";

  MediaRipple(ShadeLayout layout) { this.layout = layout; }

  void install(PanelRuntime r) throws ReflectiveOperationException {
    String media = "com.android.systemui.media.remedia.";
    try {
      r.type(media + "ui.compose.RippleEffect");
      status = "native";
      return;
    } catch (ClassNotFoundException older) { /* 17.0.2 retains only the View implementation. */ }
    String effects = "com.android.systemui.surfaceeffects.";
    String core = effects + "core.ripple.", ui = effects + "view.ripple.";
    Class<?> shape = r.type(core + "RippleShader$RippleShape");
    Class<?> fade = r.type(core + "RippleShader$FadeParams");
    circle = shape.getField("CIRCLE").get(null);
    config = r.type(core + "RippleAnimationConfig").getConstructor(shape, long.class, float.class,
        float.class, float.class, float.class, float.class, int.class, int.class, float.class, fade, fade,
        fade, boolean.class);
    animation = r.type(ui + "RippleAnimation").getConstructor(config.getDeclaringClass());
    view = r.type(ui + "MultiRippleView").getConstructor(Context.class, AttributeSet.class);
    ripples = view.getDeclaringClass().getMethod("getRipples");
    controller = r.type(ui + "MultiRippleController").getConstructor(view.getDeclaringClass());
    play = controller.getDeclaringClass().getMethod("play", animation.getDeclaringClass());
    String models = media + "ui.viewmodel.";
    Class<?> model = r.type(models + "MediaViewModel"), card = r.type(models + "MediaCardViewModel");
    cards = model.getMethod("getCards");
    key = card.getMethod("getKey");
    colors = card.getMethod("getColorScheme");
    primary = colors.getReturnType().getMethod("getPrimary-0d7_KjU");
    argb = r.type("androidx.compose.ui.graphics.ColorKt").getMethod("toArgb-8_81llA", long.class);

    // Both the play button and the secondary controls log and dispatch an
    // action here. The device picker, seek bar and card body use other routes.
    Class<?> action = r.type(media + "domain.model.MediaActionModel");
    Class<?> session = r.type(media + "domain.model.MediaSessionModel");
    sessionKey = session.getMethod("getKey");
    Class<?> callback = r.type("kotlin.jvm.functions.Function0");
    int hooks = 0;
    for (Method m : model.getDeclaredMethods()) {
      Class<?>[] p = m.getParameterTypes();
      if (!Modifier.isStatic(m.getModifiers()) || p.length != 4 || p[0] != model
          || !action.isAssignableFrom(p[1]) || !session.isAssignableFrom(p[2]) || p[3] != callback) continue;
      r.module.hook(m).setId("native-panels:media-ripple-" + hooks++).intercept(chain -> {
        Object result = chain.proceed();
        try { show(chain.getArg(0), chain.getArg(2)); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
          clear();
          status = "skipped";
        }
        return result;
      });
    }
    if (hooks == 0) return;
    status = "ready";
    for (int index : new int[]{6, 8}) {
      try { r.module.deoptimize(r.type(model.getName() + "$$ExternalSyntheticLambda" + index).getDeclaredMethod("invoke")); }
      catch (ReflectiveOperationException | RuntimeException ignored) {}
    }
  }

  record Target(Object node, RectF box, float x, float y) {
    float diameter() {
      return 2 * Math.max(Math.max(x, box.width() - x), Math.max(y, box.height() - y));
    }
  }

  static boolean albumTag(Object tag) {
    return "com.android.systemui:id/album_art".equals(tag) || "album_art".equals(tag);
  }

  static Target target(Object node, RectF box, RectF button, float x, float y) {
    if (box.isEmpty() || !box.contains(x, y)) return null;
    if (button != null && box.contains(button) && button.width() < box.width() / 2
        && button.contains(x, y)) {
      x = button.centerX();
      y = button.centerY();
    }
    return new Target(node, box, x - box.left, y - box.top);
  }

  private void show(Object model, Object session) throws ReflectiveOperationException {
    ShadeDecor owner = layout.touchOwner();
    if (owner == null || !owner.frame.isShown() || !owner.frame.isHardwareAccelerated()) return;
    Target tap = layout.touch.mediaTap(owner);
    if (tap == null) { status = "no-target"; return; }
    Object id = sessionKey.invoke(session);
    Object scheme = null;
    for (Object card : (List<?>)cards.invoke(model)) {
      if (Objects.equals(id, key.invoke(card))) {
        scheme = colors.invoke(card);
        break;
      }
    }
    if (scheme == null) return;
    int color = (int)argb.invoke(null, primary.invoke(scheme));
    float density = owner.frame.getResources().getDisplayMetrics().density;
    Object spec = config.newInstance(circle, 1500L, tap.x, tap.y, tap.diameter(), tap.diameter(),
        density, color, 100, 0f, null, null, null, false);
    Object effect = animation.newInstance(spec);
    if (host != owner.frame || !tap.node.equals(node)) {
      clear();
      layer = (View)view.newInstance(owner.frame.getContext(), null);
      controls = controller.newInstance(layer);
      host = owner.frame;
      node = tap.node;
      layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      layer.setOutlineProvider(new ViewOutlineProvider() {
        @Override public void getOutline(View v, Outline outline) {
          outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 32 * density);
        }
      });
      layer.setClipToOutline(true);
      position(tap.box);
      host.getOverlay().add(layer);
      host.addOnAttachStateChangeListener(this);
      host.getViewTreeObserver().addOnPreDrawListener(this);
    }
    play.invoke(controls, effect);
    played++;
    status = "played";
  }

  private void position(RectF box) {
    host.getLocationInWindow(location);
    int x = Math.round(box.left) - location[0], y = Math.round(box.top) - location[1];
    int right = x + Math.round(box.width()), bottom = y + Math.round(box.height());
    if (x != layer.getLeft() || y != layer.getTop() || right != layer.getRight() || bottom != layer.getBottom())
      layer.layout(x, y, right, bottom);
  }

  @Override public boolean onPreDraw() {
    if (host == null) return true;
    try {
      ShadeDecor owner = layout.touchOwner();
      if (owner == null || host != owner.frame || !host.isShown() || ((List<?>)ripples.invoke(layer)).isEmpty())
        clear();
      else {
        RectF box = layout.touch.nodeBounds(node);
        if (box.isEmpty()) clear();
        else position(box);
      }
    } catch (ReflectiveOperationException | RuntimeException | LinkageError detached) { clear(); }
    return true;
  }

  @Override public void onViewAttachedToWindow(View v) {}
  @Override public void onViewDetachedFromWindow(View v) { clear(); }

  void clear() {
    if (host != null) {
      host.removeOnAttachStateChangeListener(this);
      ViewTreeObserver observer = host.getViewTreeObserver();
      if (observer.isAlive()) observer.removeOnPreDrawListener(this);
      host.getOverlay().remove(layer);
    }
    host = null;
    node = controls = layer = null;
  }

  String report() { return status + "/" + played; }
}
