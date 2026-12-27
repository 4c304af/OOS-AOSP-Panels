package dev.oos.nativepanels;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
    select(selected);
  }

  @Override public void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putString(TAG, selected.name());
  }

  private void select(LauncherIconShape shape) {
    selected = shape;
    for (int i = 0; i < grid.getChildCount(); i++) {
      RadioButton button = (RadioButton)grid.getChildAt(i);
      button.setChecked(button.getTag() == shape);
    }
    system.setSelected(shape == LauncherIconShape.SYSTEM);
    system.setCompoundDrawablesRelativeWithIntrinsicBounds(
        system.isSelected() ? com.google.android.material.R.drawable.m3_ic_check_24px : 0, 0, 0, 0);
  }

  private static final class ShapeButton extends MaterialRadioButton {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mask;

    ShapeButton(Context context, Path mask) {
      super(context);
      this.mask = mask;
      setButtonDrawable(null);
      ink.setColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary));
      ink.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onDraw(Canvas canvas) {
      // Use the launcher's actual mask for both the silhouette and its selection outline.
      float unit = Math.min(getWidth(), getHeight()) / 56f;
      int save = canvas.save();
      canvas.translate(getWidth() / 2f, getHeight() / 2f);
      if (isChecked()) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(3f * LauncherIconShape.SIZE / 45f);
        drawMask(canvas, 45f * unit);
      }
      ink.setStyle(Paint.Style.FILL);
      drawMask(canvas, 34f * unit);
      canvas.restoreToCount(save);
    }

    private void drawMask(Canvas canvas, float size) {
      int save = canvas.save();
      canvas.translate(-size / 2, -size / 2);
      canvas.scale(size / LauncherIconShape.SIZE, size / LauncherIconShape.SIZE);
      canvas.drawPath(mask, ink);
      canvas.restoreToCount(save);
    }
  }
}
