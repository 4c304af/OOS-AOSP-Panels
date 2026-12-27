package dev.oos.nativepanels;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.fragment.app.DialogFragment;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.motion.MotionUtils;
import com.google.android.material.radiobutton.MaterialRadioButton;

public final class LauncherShapeDialog extends DialogFragment {
  static final String TAG = CombinedQsSettings.LAUNCHER_SHAPE;
  private LauncherIconShape selected;
  private GridLayout grid;
  private Button system;

  @Override public Dialog onCreateDialog(Bundle state) {
    var builder = new MaterialAlertDialogBuilder(requireContext());
    Context context = builder.getContext();
    selected = state == null ? LauncherIconShape.read(context) : LauncherIconShape.parse(state.getString(TAG));
    String[] labels = getResources().getStringArray(R.array.launcher_shapes);
    float density = getResources().getDisplayMetrics().density;
    ScrollView scroll = new ScrollView(context);
    grid = new GridLayout(context);
    grid.setColumnCount(4);
    int inset = Math.round(24 * density);
    grid.setPadding(inset, Math.round(12 * density), inset, 0);
    scroll.addView(grid);
    for (LauncherIconShape shape : LauncherIconShape.values()) {
      if (shape == LauncherIconShape.SYSTEM) continue;
      ShapeButton button = new ShapeButton(context, shape.mask());
      button.setTag(shape);
      button.setContentDescription(labels[shape.ordinal()]);
      button.setTooltipText(button.getContentDescription());
      button.setOnClickListener(v -> select(shape));
      GridLayout.LayoutParams cell = new GridLayout.LayoutParams();
      cell.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
      cell.width = 0;
      cell.height = Math.round(56 * density);
      grid.addView(button, cell);
    }
    return builder.setTitle(R.string.shape_title).setView(scroll)
        .setNeutralButton(R.string.shape_default, null)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.shape_save, (dialog, which) -> {
          Bundle result = new Bundle();
          result.putString(TAG, selected.name());
          getParentFragmentManager().setFragmentResult(TAG, result);
        }).create();
  }

  @Override public void onStart() {
    super.onStart();
    system = ((AlertDialog)requireDialog()).getButton(AlertDialog.BUTTON_NEUTRAL);
    system.setContentDescription(getResources().getStringArray(R.array.launcher_shapes)[LauncherIconShape.SYSTEM.ordinal()]);
    system.setTooltipText(system.getContentDescription());
    system.setCompoundDrawableTintList(system.getTextColors());
    // The neutral action is a choice too. Only Save commits the pending selection.
    system.setOnClickListener(v -> select(LauncherIconShape.SYSTEM));
    showSelection(null, selected);
  }

  @Override public void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putString(TAG, selected.name());
  }

  private void select(LauncherIconShape shape) {
    if (selected == shape) return;
    showSelection(selected, shape);
  }

  private void showSelection(LauncherIconShape previous, LauncherIconShape shape) {
    boolean animate = previous != null && ValueAnimator.areAnimatorsEnabled();
    selected = shape;
    for (int i = 0; i < grid.getChildCount(); i++) {
      ShapeButton button = (ShapeButton)grid.getChildAt(i);
      if (animate && button.getTag() != previous && button.getTag() != shape) continue;
      button.showChoice(button.getTag() == shape, animate);
    }
    system.setSelected(shape == LauncherIconShape.SYSTEM);
    system.setCompoundDrawablesRelativeWithIntrinsicBounds(
        system.isSelected() ? com.google.android.material.R.drawable.m3_ic_check_24px : 0, 0, 0, 0);
  }

  private static final class ShapeButton extends MaterialRadioButton {
    private static final float ICON = 34f, GAP = 4f, BORDER = 3f;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mask;
    private final Path ring;
    private final ValueAnimator fade = new ValueAnimator();
    private final SpringAnimation bounce = new SpringAnimation(this, DynamicAnimation.SCALE_X, 1f);
    private int ringAlpha;

    ShapeButton(Context context, Path mask) {
      super(context);
      this.mask = mask;
      // Offset the actual contour. Scaling the whole mask pinches the gap at concave edges.
      ring = outset(mask, GAP + BORDER);
      ring.op(outset(mask, GAP), Path.Op.DIFFERENCE);
      setButtonDrawable(null);
      ink.setColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary));
      fade.setDuration(MotionUtils.resolveThemeDuration(context,
          com.google.android.material.R.attr.motionDurationMedium2, (int)fade.getDuration()));
      fade.setInterpolator(AnimationUtils.loadInterpolator(context, android.R.interpolator.fast_out_slow_in));
      fade.addUpdateListener(a -> {
        ringAlpha = (int)a.getAnimatedValue();
        invalidate();
      });
      bounce.getSpring().setDampingRatio(SpringForce.DAMPING_RATIO_HIGH_BOUNCY);
      bounce.addUpdateListener((a, scale, velocity) -> setScaleY(scale));
    }

    private static Path outset(Path mask, float distance) {
      Paint offset = new Paint();
      offset.setStyle(Paint.Style.FILL_AND_STROKE);
      offset.setStrokeJoin(Paint.Join.ROUND);
      offset.setStrokeWidth(2 * distance * LauncherIconShape.SIZE / ICON);
      Path result = new Path();
      offset.getFillPath(mask, result);
      return result;
    }

    void showChoice(boolean checked, boolean animate) {
      // RadioButton may already have toggled itself before the click listener runs.
      setChecked(checked);
      int target = checked ? 255 : 0;
      if (!animate || !isLaidOut()) {
        fade.cancel();
        bounce.cancel();
        setScaleX(1f);
        setScaleY(1f);
        ringAlpha = target;
        invalidate();
        return;
      }
      fade.cancel();
      fade.setIntValues(ringAlpha, target);
      fade.start();
      if (checked) {
        // The reference peaks at about 1.10x, then rebounds around the resting size.
        bounce.setStartVelocity(5f).start();
      }
    }

    @Override protected void onDetachedFromWindow() {
      fade.cancel();
      bounce.cancel();
      super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
      float unit = Math.min(getWidth(), getHeight()) / 56f;
      int save = canvas.save();
      canvas.translate(getWidth() / 2f, getHeight() / 2f);
      float scale = ICON * unit / LauncherIconShape.SIZE;
      canvas.scale(scale, scale);
      canvas.translate(-LauncherIconShape.SIZE / 2, -LauncherIconShape.SIZE / 2);
      if (ringAlpha > 0) {
        ink.setAlpha(ringAlpha);
        canvas.drawPath(ring, ink);
        ink.setAlpha(255);
      }
      canvas.drawPath(mask, ink);
      canvas.restoreToCount(save);
    }
  }
}
