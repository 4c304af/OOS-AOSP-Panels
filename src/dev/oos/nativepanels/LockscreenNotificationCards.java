package dev.oos.nativepanels;

import android.app.Notification;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.view.Display;
import android.view.View;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/** Owns only a locked row's background; the system still owns all content and interaction. */
final class LockscreenNotificationCards {
  private final PanelRuntime runtime;
  private final Map<View, Artwork> artwork = new WeakHashMap<>();
  private volatile Boolean enabled;
  private Class<?> rowType;
  private Field keyguard, publicContent, appearing, backgroundAnimation, drawableAlpha;
  private Field clipTop, clipBottom, topOverlap, bottomOverlap, bottomRounded, bottomClips;
  private Field overlayInteractor, backgroundExtension, aodRepository, normalBackground;
  private Method actualWidth, actualHeight, alignedRight, headsUp, guts, launching;
  private Method entryAdapter, adapterSbn, adapterColorized;
  private Method aodDrawable, aodProgress, overlayShowing, drawListener, invokeListener;
  private int calls, lockedCalls, draws, publicDraws, nativeTransitions, keyguardInvalidations;
  private boolean ready;
  private CapsuleNotificationBackground capsules;
  private String problem = "";
  private String lastDecision = "not drawn";

  LockscreenNotificationCards(PanelRuntime runtime) { this.runtime = runtime; }

  void install() throws ReflectiveOperationException {
    capsules = new CapsuleNotificationBackground(runtime, this::enabled);
    try { capsules.install(); }
    catch (ReflectiveOperationException | RuntimeException unavailable) {
      // Some ROM variants keep ordinary rows without the optional capsule UI.
      runtime.module.log(android.util.Log.WARN, "OOSNativePanels",
          "Optional lockscreen capsule background unavailable", unavailable);
    }
    rowType = runtime.type("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
    Class<?> background = runtime.type("com.android.systemui.statusbar.notification.row.NotificationBackgroundView");
    Class<?> extension = runtime.type("com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp");
    keyguard = Reflect.field(rowType, "mOnKeyguard");
    normalBackground = Reflect.field(rowType, "mBackgroundNormal");
    publicContent = Reflect.field(rowType, "mShowingPublic");
    appearing = Reflect.optionalField(rowType, "mDrawingAppearAnimation");
    headsUp = rowType.getMethod("isHeadsUpState");
    guts = rowType.getMethod("areGutsExposed");
    launching = rowType.getMethod("isExpandAnimationRunning");
    entryAdapter = rowType.getMethod("getEntryAdapter");
    adapterSbn = entryAdapter.getReturnType().getMethod("getSbn");
    adapterColorized = entryAdapter.getReturnType().getMethod("isColorized");
    actualWidth = background.getMethod("getActualWidth");
    actualHeight = background.getMethod("getActualHeight");
    alignedRight = background.getMethod("isAlignedToRight");
    backgroundAnimation = Reflect.field(background, "mExpandAnimationRunning");
    drawableAlpha = Reflect.field(background, "mDrawableAlpha");
    clipTop = Reflect.field(background, "mClipTopAmount");
    clipBottom = Reflect.field(background, "mClipBottomAmount");
    topOverlap = Reflect.field(background, "mTopOverlap");
    bottomOverlap = Reflect.field(background, "mBottomOverlap");
    bottomRounded = Reflect.field(background, "mBottomIsRounded");
    bottomClips = Reflect.field(background, "mBottomAmountClips");
    backgroundExtension = Reflect.field(background, "mExt");
    aodDrawable = Reflect.method(extension, "getPanoramicAodDrawable");
    aodRepository = Reflect.field(extension, "oplusPanoramicAodRepository");
    aodProgress = Reflect.method(aodRepository.getType(), "getPanoramicAodProgress");
    overlayInteractor = Reflect.field(extension, "oplusNotificationOverlayInteractor");
    overlayShowing = Reflect.method(overlayInteractor.getType(), "isOverlayShowing",
        runtime.type("com.android.systemui.statusbar.notification.row.ExpandableView"), boolean.class);
    drawListener = Reflect.method(extension, "getOnDrawListener");
    invokeListener = runtime.type("kotlin.jvm.functions.Function0").getMethod("invoke");
    // The visible lockscreen group is a NotificationBackgroundView. Own its draw
    // entry instead of depending on ART retaining the internal Ext.draw call.
    Method draw = Reflect.method(background, "onDraw", Canvas.class);
    runtime.module.hook(draw).setId("native-panels:lockscreen-notification-background")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          calls++;
          try {
            View view = (View)chain.getThisObject();
            View row = view.getParent() instanceof View parent ? parent : null;
            if (!canDraw(view, row)) return chain.proceed();
            lockedCalls++;
            Object owner = backgroundExtension.get(view);
            if (!extension.isInstance(owner)) {
              lastDecision = "unknown background extension";
              return chain.proceed();
            }
            // OOS puts blur, stacked masks and AOD art in this one draw method.
            // Yield the whole draw while an independent overlay or AOD owns it;
            // never leave a flat replacement under a second vendor surface.
            if (((Number)aodProgress.invoke(aodRepository.get(owner))).floatValue() != 0f
                || aodDrawable.invoke(owner) != null
                || (boolean)overlayShowing.invoke(overlayInteractor.get(owner), row, true)) {
              nativeTransitions++;
              lastDecision = "native AOD or overlay";
              return chain.proceed();
            }
            Object listener = drawListener.invoke(owner);
            if (listener != null) invokeListener.invoke(listener);
            if (drawBackground(view, row, (Canvas)chain.getArg(0))) {
              lastDecision = "painted";
              return null;
            }
            lastDecision = "empty bounds or missing surface color";
          } catch (ReflectiveOperationException | RuntimeException failure) {
            problem = failure.toString();
            lastDecision = "draw error";
          }
          return chain.proceed();
        });
    // setOnKeyguard only changes the native flags when expansion stays the same.
    // A group can otherwise reuse the background RenderNode recorded while it
    // was unlocked, without calling either background onDraw or Ext.draw again.
    runtime.module.hook(Reflect.method(rowType, "setOnKeyguard", boolean.class))
        .setId("native-panels:lockscreen-notification-background-refresh")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          View row = (View)chain.getThisObject();
          boolean before = keyguard.getBoolean(row);
          Object result = chain.proceed();
          if (before != keyguard.getBoolean(row) && enabled(row.getContext())) {
            View view = (View)normalBackground.get(row);
            if (view != null) {
              view.invalidate();
              keyguardInvalidations++;
            }
          }
          return result;
        });
    ready = true;
  }

  private boolean enabled(Context context) {
    if (enabled == null) {
      String key = CombinedQsSettings.AOSP_LOCKSCREEN_NOTIFICATIONS;
      try {
        Bundle result = context.getContentResolver().call(CombinedQsSettings.URI, key, null, null);
        if (result != null && result.containsKey(key)) enabled = result.getBoolean(key, false);
      } catch (RuntimeException unavailable) { /* Retry once the module provider is available. */ }
    }
    return Boolean.TRUE.equals(enabled);
  }

  boolean canDraw(View background, View row) throws ReflectiveOperationException {
    if (row == null || !rowType.isInstance(row)) return reject("not a notification row");
    // Resolve the preference even on an unlocked pass. A null setting must mean
    // the provider is unavailable, rather than a short-circuited keyguard test.
    if (!enabled(background.getContext())) return reject("disabled or settings unavailable");
    if (!keyguard.getBoolean(row)) return reject("row not on keyguard");
    if ((boolean)headsUp.invoke(row)) return reject("heads up");
    if ((boolean)guts.invoke(row)) return reject("guts");
    if ((boolean)launching.invoke(row) || backgroundAnimation.getBoolean(background)
        || (appearing != null && appearing.getBoolean(row))) return reject("native animation");
    Display display = background.getDisplay();
    if (display != null && display.getState() != Display.STATE_ON) return reject("display not on");
    // A redacted/public row receives the neutral surface without consulting its
    // private notification's colors. Native sensitive-content visibility is untouched.
    if (publicContent.getBoolean(row)) return true;
    Object adapter = entryAdapter.invoke(row);
    if (adapter == null) return reject("unbound row");
    if ((boolean)adapterColorized.invoke(adapter)) return reject("colorized row");
    StatusBarNotification status = (StatusBarNotification)adapterSbn.invoke(adapter);
    Notification notification = status == null ? null : status.getNotification();
    if (notification == null) return reject("missing notification");
    String style = notification.extras == null ? null : notification.extras.getString(Notification.EXTRA_TEMPLATE);
    NotificationCards.Surface surface = NotificationCards.surface(style, notification.category, false, false);
    if (!surface.usesShadeBackground()) return reject("native " + surface);
    return true;
  }

  private boolean reject(String reason) { lastDecision = reason; return false; }

  /** No content view, notification visibility, geometry, or click handler is written here. */
  boolean drawBackground(View background, View row, Canvas canvas) throws ReflectiveOperationException {
    int width = (int)actualWidth.invoke(background), height = (int)actualHeight.invoke(background);
    int top = Math.max(clipTop.getInt(background), topOverlap.getInt(background));
    int bottom = Math.max(clipBottom.getInt(background), bottomOverlap.getInt(background));
    if (width <= 0 || height <= 0 || top + bottom >= height) return false;
    int color = surfaceColor(background.getContext());
    if (color == 0) return false;
    Artwork art = artwork.get(background);
    if (art == null) { art = new Artwork(background); artwork.put(background, art); }
    art.fill.setColor(color);
    float density = background.getResources().getDisplayMetrics().density;
    art.fill.setCornerRadius(16f * density);
    int alpha = Math.max(0, Math.min(255, drawableAlpha.getInt(background)));
    art.ripple.setAlpha(alpha);
    art.ripple.setState(background.getDrawableState());
    art.ripple.setLayoutDirection(background.getLayoutDirection());
    int left = (boolean)alignedRight.invoke(background) ? background.getWidth() - width : 0;
    int artHeight = bottomRounded.getBoolean(background) && bottomClips.getBoolean(background)
        ? height - bottom : height;
    art.ripple.setBounds(left, 0, left + width, artHeight);
    int save = canvas.save();
    try {
      canvas.clipRect(0, top, background.getWidth(), height - bottom);
      art.ripple.draw(canvas);
    } finally { canvas.restoreToCount(save); }
    draws++;
    if (publicContent.getBoolean(row)) publicDraws++;
    return true;
  }

  private static int surfaceColor(Context context) {
    boolean dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
    int id = context.getResources().getIdentifier(
        dark ? "system_surface_container_dark" : "system_surface_container_light", "color", "android");
    return id == 0 ? 0 : context.getColor(id) | 0xff000000;
  }

  String report() {
    return "AOSP lockscreen notifications: ready=" + ready + " enabled=" + enabled
        + " calls=" + calls + " lockedCalls=" + lockedCalls
        + " keyguardInvalidations=" + keyguardInvalidations
        + " backgrounds=" + draws + " public=" + publicDraws + " nativeTransitions=" + nativeTransitions
        + " last=" + lastDecision
        + (capsules == null ? "" : " " + capsules.report())
        + (problem.isEmpty() ? "" : " error=" + problem);
  }

  private static final class Artwork implements Drawable.Callback {
    final GradientDrawable fill = new GradientDrawable();
    final RippleDrawable ripple;
    final WeakReference<View> owner;
    Artwork(View view) {
      owner = new WeakReference<>(view);
      int id = view.getResources().getIdentifier("notification_ripple_untinted_color", "color", Protocol.TARGET);
      int ink = id == 0 ? 0x20000000 : view.getContext().getColor(id);
      ripple = new RippleDrawable(ColorStateList.valueOf(ink), fill, null);
      ripple.setCallback(this);
    }
    @Override public void invalidateDrawable(Drawable who) {
      View view = owner.get();
      if (view != null) view.invalidate();
    }
    @Override public void scheduleDrawable(Drawable who, Runnable what, long when) {
      View view = owner.get();
      if (view != null && view.getHandler() != null) view.getHandler().postAtTime(what, who, when);
    }
    @Override public void unscheduleDrawable(Drawable who, Runnable what) {
      View view = owner.get();
      if (view != null) view.removeCallbacks(what);
    }
  }
}
