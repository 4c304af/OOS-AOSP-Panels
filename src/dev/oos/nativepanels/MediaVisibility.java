package dev.oos.nativepanels;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Visibility for the Compose carousel, independent of the unused legacy MediaHost. */
final class MediaVisibility implements BooleanSupplier {
  private final BooleanSupplier shade;
  private final Supplier<CombinedMedia.Scenes> scene;
  private final boolean compact;

  MediaVisibility(BooleanSupplier shade, Supplier<CombinedMedia.Scenes> scene, boolean compact) {
    this.shade = shade;
    this.scene = scene;
    this.compact = compact;
  }

  @Override public boolean getAsBoolean() { return shade.getAsBoolean() && scene.get().visible(compact); }

  /** Replace only a stale DeviceEntry lockscreen gate, preserving native media eligibility. */
  static boolean reconcileLockscreen(boolean nativeVisible, boolean nativeLocked, boolean actualLocked,
      boolean eligibleMedia, boolean allowMediaOnLockscreen) {
    if (nativeLocked == actualLocked) return nativeVisible;
    return eligibleMedia && (!actualLocked || allowMediaOnLockscreen);
  }
}
