package dev.oos.nativepanels;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spannable;
import android.text.style.ForegroundColorSpan;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import com.google.android.material.textview.MaterialTextView;

/** The version unlocks an alternate home title. The app and launcher names never change. */
final class HomeTitle extends MaterialTextView {
  private static final String EGRET = "egret";
  private static final int TAPS = 7, MAX_GAP_MS = 700;
  private final SharedPreferences preferences;
  private final GestureDetector gestures;
  private final Rect line = new Rect();
  private final ForegroundColorSpan hidden = new ForegroundColorSpan(Color.TRANSPARENT);
  private Drawable artwork;
  private boolean showingEgret;
  private int versionStart, versionEnd, taps;
  private long lastTap;

  HomeTitle(Context context) {
    super(context);
    preferences = context.getSharedPreferences("home_title", Context.MODE_PRIVATE);
    gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
      @Override public boolean onDown(MotionEvent e) {
        if (onVersion(e)) return true;
        taps = 0;
        return false;
      }

      @Override public boolean onSingleTapUp(MotionEvent e) {
        return onVersion(e) && performClick();
      }
    });
    // Every tap counts individually, including the second tap of a double tap.
    gestures.setOnDoubleTapListener(null);
    setOnClickListener(v -> {
      long now = SystemClock.uptimeMillis();
      if (now - lastTap > MAX_GAP_MS) taps = 0;
      lastTap = now;
      boolean toggle = ++taps == TAPS;
      performHapticFeedback(toggle ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.CLOCK_TICK);
      if (!toggle) return;
      taps = 0;
      updateArtwork(!showingEgret);
      preferences.edit().putBoolean(EGRET, showingEgret).apply();
    });
  }

  void bind(CharSequence heading, int start, int end) {
    versionStart = start;
    versionEnd = end;
    setText(heading, BufferType.SPANNABLE);
    updateArtwork(preferences.getBoolean(EGRET, false));
  }

  boolean hasJapaneseWordmark() {
    return "ja".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
  }

  private void updateArtwork(boolean showEgret) {
    showingEgret = showEgret;
    if (showEgret) {
      artwork = getContext().getDrawable(R.drawable.shirasagi_egret).mutate();
    } else if (hasJapaneseWordmark()) {
      artwork = getContext().getDrawable(R.drawable.shirasagi_wordmark).mutate();
    } else {
      artwork = null;
    }
    // Keep the name's original text metrics, wrap points and accessibility label.
    Spannable text = (Spannable) getText();
    if (artwork != null) {
      text.setSpan(hidden, 0, versionStart - 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    } else {
      text.removeSpan(hidden);
    }
    invalidate();
  }

  @Override public boolean onTouchEvent(MotionEvent event) {
    return gestures.onTouchEvent(event);
  }

  private boolean onVersion(MotionEvent event) {
    Layout layout = getLayout();
    if (layout == null) return false;
    int row = layout.getLineForOffset(versionStart);
    getLineBounds(row, line);
    float y = event.getY() + getScrollY();
    if (row > 0 && y < line.top) return false;
    float left = layout.getPrimaryHorizontal(versionStart);
    float right = layout.getPrimaryHorizontal(versionEnd);
    float radius = 24 * getResources().getDisplayMetrics().density;
    float x = event.getX() + getScrollX() - getCompoundPaddingLeft();
    return Math.abs(x - (left + right) / 2) <= Math.max(radius, Math.abs(right - left) / 2)
        && Math.abs(y - line.exactCenterY()) <= Math.max(radius, line.height() / 2f);
  }

  @Override protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (artwork == null) return;
    Layout layout = getLayout();
    getLineBounds(0, line);
    boolean stacked = layout.getLineForOffset(versionStart) > 0;
    float end = stacked ? layout.getLineRight(0) : layout.getPrimaryHorizontal(versionStart - 1);
    float available = end - layout.getLineLeft(0);
    float aspect = (float) artwork.getIntrinsicWidth() / artwork.getIntrinsicHeight();
    float gap = 4 * getResources().getDisplayMetrics().density;
    int height = Math.round(Math.min(available / aspect, stacked ? line.height() - gap : getHeight()));
    int x = getCompoundPaddingLeft() + Math.round(layout.getLineLeft(0));
    int y = stacked ? line.top : (getHeight() - height) / 2;
    artwork.setBounds(x, y, x + Math.round(height * aspect), y + height);
    artwork.setTint(getCurrentTextColor());
    artwork.draw(canvas);
  }
}
