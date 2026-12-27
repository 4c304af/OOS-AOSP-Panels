package dev.oos.nativepanels;

import android.content.Context;
import android.content.pm.PackageManager;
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
  static final String CAMERA_FALLBACK = "ic_videocam_outline";
  record Art(Drawable drawable, String source) {}
  private final int viewportDp;
  private final float density;

  static Drawable load(Context context, String resource) {
    return resolve(context, resource).drawable();
  }

  static Art resolve(Context context, String resource) {
    if (CAMERA.equals(resource)) return camera(context);
    return new Art(dot(context), DOT);
  }

  private static Art camera(Context context) {
    // The edit list may be loaded using a user context with no SystemUI resources.
    // Also try the APK file path when name lookup is unavailable or overlaid.
    Resources res = context.getResources();
    Art found = camera(res, context.getTheme());
    if (found != null) return found;
    try {
      Resources system = context.getPackageManager().getResourcesForApplication(Protocol.TARGET);
      if (system != res) found = camera(system, context.getTheme());
    } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
      // ROMs without the OEM vector still need a symbol distinct from native recording.
    }
    if (found != null) return found;
    Resources module = ShelfIcon.resources(context);
    int id = module.getIdentifier(CAMERA_FALLBACK, "drawable", BuildConfig.APPLICATION_ID);
    return new Art(module.getDrawable(id, null), CAMERA_FALLBACK);
  }

  private static Art camera(Resources res, Resources.Theme theme) {
    for (String name : new String[]{CAMERA, "status_bar_qs_screenrecord_full_record"}) {
      Resources.Theme tint = CAMERA.equals(name) ? null : theme;
      try (XmlResourceParser xml = res.getAssets().openXmlResourceParser("res/drawable/" + name + ".xml")) {
        Drawable icon = Drawable.createFromXml(res, xml, tint);
        if (!(icon instanceof Animatable)) return new Art(icon, name + "/apk");
      } catch (IOException | XmlPullParserException | RuntimeException unavailable) {
        // Compiled resources may have shortened file names.
      }
      int id = res.getIdentifier(name, "drawable", Protocol.TARGET);
      if (id == 0) continue;
      try (XmlResourceParser xml = res.getXml(id)) {
        Drawable icon = Drawable.createFromXml(res, xml, tint);
        if (!(icon instanceof Animatable)) return new Art(icon, name);
      } catch (IOException | XmlPullParserException | RuntimeException unavailable) {
        // Try the other static camera variant.
      }
    }
    return null;
  }

  private static Drawable dot(Context context) {
    Resources res = context.getResources();
    int id = res.getIdentifier(DOT, "drawable", Protocol.TARGET);
    Drawable glyph = null;
    if (id != 0) {
      try { glyph = context.getDrawable(id); }
      catch (Resources.NotFoundException unavailable) { /* Use the fallback below. */ }
    }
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
