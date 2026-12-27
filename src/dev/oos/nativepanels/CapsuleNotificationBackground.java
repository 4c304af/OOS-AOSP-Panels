package dev.oos.nativepanels;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Display;
import android.view.View;
import android.view.ViewParent;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Predicate;

/** Styles the optional ColorOS capsule background without changing its notification content. */
final class CapsuleNotificationBackground {
  private final PanelRuntime runtime;
  private final Predicate<Context> enabled;
  private final ThreadLocal<Clip> drawingClip = new ThreadLocal<>();
  private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF bounds = new RectF();
  private Class<?> itemType;
  private Method pathProvider, clipRect, aodProgress, expandAnimation, blurView, itemBackground, capsuleHelper;
  private Field helperPath, immersive, aodRepository, scrimPaint;
  private int calls, draws, nativeTransitions;
  private boolean ready;
  private String problem = "";

  CapsuleNotificationBackground(PanelRuntime runtime, Predicate<Context> enabled) {
    this.runtime = runtime;
    this.enabled = enabled;
  }

  void install() throws ReflectiveOperationException {
    String root = "com.oplus.systemui.notification.lockscreen.";
    itemType = runtime.type(root + "capsule.CapsuleItemView");
    Class<?> helper = runtime.type(root + "capsule.CapsuleBackgroundHelper");
    Class<?> provider = runtime.type(root + "effect.AutoRoundRectPathProvider");
    helperPath = Reflect.field(helper, "pathProvider");
    immersive = Reflect.field(helper, "isImmersiveState");
    aodRepository = Reflect.field(helper, "oplusPanoramicAodRepository");
    scrimPaint = Reflect.field(helper, "scrimPaint");
    aodProgress = Reflect.method(aodRepository.getType(), "getPanoramicAodProgress");
    clipRect = Reflect.method(provider, "getClipRect");
    pathProvider = Reflect.method(itemType, "getPathProvider");
    expandAnimation = Reflect.method(itemType, "isExpandAnimationRunning");
    blurView = Reflect.method(itemType, "getBlurView");
    itemBackground = Reflect.method(itemType, "getBgView");
    capsuleHelper = Reflect.method(itemBackground.getReturnType(), "getCapsuleHelper");
    Method draw = Reflect.method(helper, "drawCapsuleBg", View.class, Canvas.class);
    runtime.module.hook(draw).setId("native-panels:lockscreen-capsule-background")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          calls++;
          View background = (View)chain.getArg(0);
          try {
            View item = owner(background);
            Object currentHelper = chain.getThisObject();
            if (!active(background, item) || immersive.getBoolean(currentHelper)
                || ((Number)aodProgress.invoke(aodRepository.get(currentHelper))).floatValue() != 0f) {
              nativeTransitions++;
              return chain.proceed();
            }
            Object providerObject = helperPath.get(currentHelper);
            Rect rect = providerObject == null ? null : (Rect)clipRect.invoke(providerObject);
            int color = surfaceColor(background.getContext());
            if (rect == null || rect.isEmpty() || color == 0) return chain.proceed();
            // View/ancestor alpha and transforms have already been applied to this
            // canvas. Do not multiply View.alpha again or alter native clip metadata.
            drawSurface((Canvas)chain.getArg(1), rect, color, 255,
                16f * background.getResources().getDisplayMetrics().density);
            Paint dim = (Paint)scrimPaint.get(currentHelper);
            if (dim != null && dim.getAlpha() > 0) {
              bounds.set(rect);
              ((Canvas)chain.getArg(1)).drawRoundRect(bounds, radius(background), radius(background), dim);
            }
            draws++;
            return null;
          } catch (ReflectiveOperationException | RuntimeException failure) {
            problem = failure.toString();
            return chain.proceed();
          }
        });
    // CapsuleItemView clips its blur wrapper to the original pill. Replace only
    // that background subtree's path; text and touch clipping retain native paths.
    Method child = Reflect.method(itemType, "drawChild", Canvas.class, View.class, long.class);
    runtime.module.hook(child).setId("native-panels:lockscreen-capsule-background-clip-scope")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          View item = (View)chain.getThisObject();
          if (chain.getArg(1) != blurView.invoke(item) || !active(item, item)) return chain.proceed();
          Object providerObject = pathProvider.invoke(item);
          Rect rect = (Rect)clipRect.invoke(providerObject);
          if (rect == null || rect.isEmpty()) return chain.proceed();
          Clip previous = drawingClip.get();
          Clip current = new Clip(providerObject, rect, radius(item));
          drawingClip.set(current);
          try { return chain.proceed(); }
          finally {
            if (previous == null) drawingClip.remove(); else drawingClip.set(previous);
          }
        });
    Method path = Reflect.method(provider, "getClipPath");
    runtime.module.hook(path).setId("native-panels:lockscreen-capsule-background-clip")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          Clip clip = drawingClip.get();
          return clip != null && clip.provider == chain.getThisObject() ? clip.path : chain.proceed();
        });
    // Both methods can contain an inlined helper/getter in the ROM's compiled code.
    try { runtime.module.deoptimize(child); } catch (RuntimeException unavailable) { /* Keep hooks. */ }
    try {
      runtime.module.deoptimize(Reflect.method(itemBackground.getReturnType(), "onDraw", Canvas.class));
    } catch (RuntimeException unavailable) { /* Keep hooks. */ }
    ready = true;
  }

  private View owner(View background) {
    if (itemType.isInstance(background)) return background;
    for (ViewParent parent = background.getParent(); parent != null; parent = parent.getParent())
      if (itemType.isInstance(parent)) return (View)parent;
    return null;
  }

  private boolean active(View view, View item) throws ReflectiveOperationException {
    if (item == null || !enabled.test(view.getContext()) || (boolean)expandAnimation.invoke(item)) return false;
    Object helper = capsuleHelper.invoke(itemBackground.invoke(item));
    if (immersive.getBoolean(helper)
        || ((Number)aodProgress.invoke(aodRepository.get(helper))).floatValue() != 0f) return false;
    Display display = view.getDisplay();
    return display == null || display.getState() == Display.STATE_ON;
  }

  private static float radius(View view) { return 16f * view.getResources().getDisplayMetrics().density; }

  private static int surfaceColor(Context context) {
    boolean night = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
    int id = context.getResources().getIdentifier(night ? "system_surface_container_dark"
        : "system_surface_container_light", "color", "android");
    return id == 0 ? 0 : context.getColor(id) | 0xff000000;
  }

  void drawSurface(Canvas canvas, Rect clip, int color, int alpha, float radius) {
    int save = canvas.save();
    try {
      canvas.clipRect(clip);
      fill.setColor(color);
      fill.setAlpha(Math.max(0, Math.min(255, alpha)));
      bounds.set(clip);
      canvas.drawRoundRect(bounds, radius, radius, fill);
    } finally { canvas.restoreToCount(save); }
  }

  String report() {
    return "capsuleReady=" + ready + " capsuleCalls=" + calls + " capsuleDraws=" + draws
        + " capsuleNative=" + nativeTransitions + (problem.isEmpty() ? "" : " capsuleError=" + problem);
  }

  private static final class Clip {
    final Object provider;
    final Path path = new Path();
    Clip(Object provider, Rect rect, float radius) {
      this.provider = provider;
      path.addRoundRect(new RectF(rect), radius, radius, Path.Direction.CW);
    }
  }
}
