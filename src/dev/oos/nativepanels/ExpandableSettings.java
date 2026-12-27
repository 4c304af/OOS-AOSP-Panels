package dev.oos.nativepanels;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** One animation per group so the QS options and OOS section can slide in opposite directions. */
final class ExpandableSettings {
  private final LinearLayout group;
  private final String preference;
  private final boolean showWhenEnabled;
  private boolean hidden;
  private ValueAnimator motionAnimator;

  ExpandableSettings(LinearLayout group, String preference, boolean showWhenEnabled) {
    this.group = group;
    this.preference = preference;
    this.showWhenEnabled = showWhenEnabled;
  }

  void cancel() {
    if (motionAnimator == null) return;
    motionAnimator.removeAllListeners();
    motionAnimator.removeAllUpdateListeners();
    motionAnimator.cancel();
    motionAnimator = null;
  }

  void refresh(boolean animate) {
    boolean enabled = CombinedQsSettings.LAUNCHER_SHAPE.equals(preference)
        ? LauncherIconShape.read(group.getContext()) != LauncherIconShape.SYSTEM
        : CombinedQsSettings.enabled(group.getContext(), preference);
    boolean hide = enabled != showWhenEnabled;
    if (hide == hidden) return;
    hidden = hide;
    int runningHeight = group.getLayoutParams().height;
    int from = group.getVisibility() == View.GONE ? 0
        : motionAnimator != null && runningHeight >= 0 ? runningHeight : group.getHeight();
    float fromAlpha = group.getVisibility() == View.GONE ? 0f : group.getAlpha();
    cancel();
    ViewGroup.LayoutParams lp = group.getLayoutParams();
    boolean motion = animate && ValueAnimator.areAnimatorsEnabled()
        && group.isAttachedToWindow() && ((View)group.getParent()).getWidth() > 0;
    if (!motion) {
      group.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
      lp.height = -2; group.setLayoutParams(lp);
      group.setAlpha(1f);
      group.setVisibility(hide ? View.GONE : View.VISIBLE);
      return;
    }
    // A single clipped container also moves the settings below it. On reversal,
    // start from the current height and alpha, even before the next layout pass.
    int width = group.getWidth();
    if (width <= 0) {
      View parent = (View)group.getParent();
      width = parent.getWidth() - parent.getPaddingStart() - parent.getPaddingEnd();
    }
    group.setVisibility(View.VISIBLE);
    group.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    int to = hide ? 0 : group.getMeasuredHeight();
    lp.height = from; group.setLayoutParams(lp); group.setAlpha(fromAlpha);
    group.setImportantForAccessibility(hide ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
    motionAnimator = animator;
    animator.setDuration(hide ? 230 : 300);
    animator.setInterpolator(new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f));
    animator.addUpdateListener(a -> {
      float t = (Float)a.getAnimatedValue();
      lp.height = Math.round(from + (to - from) * t);
      group.setLayoutParams(lp);
      group.setAlpha(fromAlpha + ((hide ? 0f : 1f) - fromAlpha) * t);
    });
    animator.addListener(new android.animation.AnimatorListenerAdapter() {
      @Override public void onAnimationEnd(android.animation.Animator ended) {
        motionAnimator = null;
        group.setVisibility(hide ? View.GONE : View.VISIBLE);
        lp.height = -2; group.setLayoutParams(lp);
        group.setAlpha(1f);
        group.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
      }
    });
    animator.start();
  }
}
