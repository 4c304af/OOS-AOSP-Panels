package dev.oos.nativepanels;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Android 17 IntentResolver surface, drag indicator and chooser_content_preview_rounded.
 * No references to the Activity or the content being shared are retained. */
final class ShareSheetStyle {
  private final int surface, high, outline, foreground, secondary;
  private final float density;

  ShareSheetStyle(Context context) {
    boolean dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
    surface = context.getColor(dark ? android.R.color.system_surface_container_dark
        : android.R.color.system_surface_container_light);
    high = context.getColor(dark ? android.R.color.system_surface_container_high_dark
        : android.R.color.system_surface_container_high_light);
    outline = context.getColor(dark ? android.R.color.system_outline_dark : android.R.color.system_outline_light);
    foreground = context.getColor(dark ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light);
    secondary = context.getColor(dark ? android.R.color.system_on_surface_variant_dark
        : android.R.color.system_on_surface_variant_light);
    density = context.getResources().getDisplayMetrics().density;
  }

  private int dp(int value) { return Math.round(value * density); }

  static View find(View root, String name) {
    int id = root.getResources().getIdentifier(name, "id", ShareSheetHook.PACKAGE);
    return id == 0 ? null : root.findViewById(id);
  }

  private View framework(View root, String name) {
    int id = root.getResources().getIdentifier(name, "id", "android");
    return id == 0 ? null : root.findViewById(id);
  }

  void surface(LinearLayout sheet) {
    // The host owns corner clipping, gesture handling and the ordering of drawer children.
    GradientDrawable handle = new GradientDrawable();
    handle.setCornerRadius(dp(2));
    handle.setColor(outline);
    LayerDrawable background = new LayerDrawable(new Drawable[]{new ColorDrawable(surface), handle});
    background.setLayerSize(1, dp(64), dp(4));
    background.setLayerGravity(1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    background.setLayerInsetTop(1, dp(8));
    int start = sheet.getPaddingStart(), end = sheet.getPaddingEnd(), bottom = sheet.getPaddingBottom();
    sheet.setBackground(background);
    sheet.setPaddingRelative(start, dp(20), end, bottom);
  }

  void preview(View root) {
    View sheet = find(root, "content_layout");
    if (sheet == null) return;
    View spacer = find(root, "nav_bar_spacer");
    if (spacer != null) spacer.setBackgroundColor(surface);
    View headline = find(sheet, "chooser_headline_row");
    View header = find(sheet, "chooser_header_row");
    AccessibilityManager accessibility = root.getContext().getSystemService(AccessibilityManager.class);
    boolean keepClose = root.getResources().getConfiguration().screenWidthDp >= 600
        || (accessibility != null && accessibility.isTouchExplorationEnabled());
    if (!keepClose && header != null && find(header, "oplus_resolve_close_icon") != null)
      header.setVisibility(View.GONE);
    if (headline != null) {
      if (!keepClose) compactHeadline(headline);
      if (find(headline, "headline") instanceof TextView title) {
        title.setTextSize(18);
        title.setTextColor(foreground);
      }
      tint(find(headline, "metadata"), secondary);
    }

    // Only style the containers. Keep thumbnails, link spans, copy and custom actions intact.
    card(find(sheet, "text_preview_layout"));
    card(framework(sheet, "content_preview_file_layout"));
    tint(framework(sheet, "content_preview_title"), foreground);
    tint(framework(sheet, "content_preview_text"), secondary);
    tint(find(sheet, "content_preview_filename"), foreground);
    tint(find(sheet, "content_preview_more_files"), secondary);
    View mixed = find(sheet, "content_preview_text");
    if (mixed != null && mixed.getParent() instanceof LinearLayout row && find(row, "image_view") != null) {
      card(row);
      tint(mixed, secondary);
    }
  }

  private void compactHeadline(View headline) {
    View cancel = find(headline, "oplus_resolve_close_icon");
    View placeholder = find(headline, "placeholder_view");
    View text = find(headline, "headline_ll");
    if (cancel == null || placeholder == null || text == null) return;
    cancel.setVisibility(View.GONE);
    placeholder.setVisibility(View.GONE);
    headline.setMinimumHeight(0);
    text.setTranslationY(0f);
    if (headline.getLayoutParams() instanceof ViewGroup.MarginLayoutParams p && p.topMargin != 0) {
      p.topMargin = 0;
      headline.setLayoutParams(p);
    }
    headline.setPaddingRelative(dp(16), 0, dp(16), dp(8));
  }

  private void card(View view) {
    if (view == null) return;
    GradientDrawable background = new GradientDrawable();
    background.setColor(high);
    background.setCornerRadius(dp(16));
    view.setBackground(background);
  }

  private static void tint(View view, int color) {
    if (view instanceof TextView label) label.setTextColor(color);
  }

  void labels(TextView primary, TextView detail) {
    primary.setTextColor(foreground);
    primary.setTextSize(12);
    if (detail != null) {
      detail.setTextColor(secondary);
      detail.setTextSize(12);
    }
  }
}
