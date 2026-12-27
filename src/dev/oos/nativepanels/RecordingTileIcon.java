package dev.oos.nativepanels;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import java.io.IOException;
import org.xmlpull.v1.XmlPullParserException;

/** Render the static SystemUI recorder artwork at the same optical size in either tile slot. */
final class RecordingTileIcon extends DrawableWrapper {
  // qs_screen_record_icon_off animates FROM the square stop symbol. Its base
  // vector has the circular center even if Compose never plays the animation.
  static final String DOT = "vd_screenrecord";
  // This variant has the same camera outline as full_record, with an opaque
  // fill even when the shade theme doesn't define couiColorLabelPrimary.
  static final String CAMERA = "status_bar_qs_screenrecord_disable";
  private final int viewportDp;
  private final float density;

  static Drawable load(Context context, String resource) {
    Resources res = context.getResources();
    int id = res.getIdentifier(resource, "drawable", Protocol.TARGET);
    if (CAMERA.equals(resource)) {
      // Use the OEM vector itself. A themed QS drawable can already have
      // been replaced with the animated AOSP recorder before we receive it.
      if (id != 0) {
        try (XmlResourceParser xml = res.getXml(id)) {
          Drawable camera = Drawable.createFromXml(res, xml, null);
          if (!(camera instanceof Animatable)) return camera;
        } catch (Resources.NotFoundException | IOException | XmlPullParserException unavailable) {
          // Some builds supply a bitmap instead of the vector.
        }
      } else {
        id = res.getIdentifier("status_bar_qs_screenrecord_full_record", "drawable", Protocol.TARGET);
      }
    }
    Drawable glyph = null;
    if (id != 0) {
      try { glyph = context.getDrawable(id); }
      catch (Resources.NotFoundException unavailable) { /* Use the fallback below. */ }
    }
    if (!DOT.equals(resource)) return glyph instanceof Animatable ? null : glyph;
    float density = res.getDisplayMetrics().density;
    if (glyph != null && !(glyph instanceof Animatable))
      return new RecordingTileIcon(glyph, 36, density);

    // Older ROMs may omit the static vector. Use the module's AOSP asset,
    // looking it up by name even if SystemUI still has the previous R class.
    Resources module = ShelfIcon.resources(context);
    int fallback = module.getIdentifier("ic_screenrecord", "drawable", BuildConfig.APPLICATION_ID);
    return new RecordingTileIcon(module.getDrawable(fallback, null), 32, density);
  }

  // The system vector occupies 17.73/24 of its viewport, the fallback 20/24.
  // Both yield a ~26.6dp ring inside the 28dp wide-tile and 32dp compact slots.
  private RecordingTileIcon(Drawable glyph, int viewportDp, float density) {
    super(glyph.mutate());
    this.viewportDp = viewportDp;
    this.density = density;
    getDrawable().setTintList(null);
  }

  @Override protected void onBoundsChange(Rect bounds) {
    int slot = Math.min(bounds.width(), bounds.height());
    if (slot <= 0) {
      super.onBoundsChange(bounds);
      return;
    }
    // Limit expansion for smaller slots on other ROMs. Only the transparent
    // margins may extend beyond the tile's original icon box.
    int size = Math.round(viewportDp * Math.min(density, slot / 28f));
    int x = Math.round(bounds.exactCenterX() - size / 2f);
    int y = Math.round(bounds.exactCenterY() - size / 2f);
    getDrawable().setBounds(x, y, x + size, y + size);
  }

  @Override public ConstantState getConstantState() {
    ConstantState child = getDrawable().getConstantState();
    if (child == null) return null;
    int size = viewportDp;
    float scale = density;
    return new ConstantState() {
      @Override public Drawable newDrawable() { return new RecordingTileIcon(child.newDrawable(), size, scale); }
      @Override public int getChangingConfigurations() { return child.getChangingConfigurations(); }
    };
  }
}
