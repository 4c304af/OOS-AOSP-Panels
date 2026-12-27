package dev.oos.nativepanels;

import static dev.oos.nativepanels.CombinedMedia.Scenes.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.Test;

public class MediaVisibilityTest {
  @Test public void anUnusedLegacyHostCannotFreezeTheNativeCardCacheAtItsInitialEmptyList() {
    boolean[] open = {false};
    CombinedMedia.Scenes[] scene = {SHARED};
    MediaVisibility visible = new MediaVisibility(() -> open[0], () -> scene[0], false);
    NativeCardCache nativeModel = new NativeCardCache(visible);
    List<String> sessions = List.of("native-session-a", "native-session-b");
    assertTrue(nativeModel.cards(sessions).isEmpty());
    open[0] = true;
    assertEquals(sessions, nativeModel.cards(sessions));
    open[0] = false; // The locked/closed scene preserves, rather than refreshes, its native list.
    List<String> changed = List.of("native-session-b");
    assertEquals(sessions, nativeModel.cards(changed));
    open[0] = true;
    assertEquals(changed, nativeModel.cards(changed));
    scene[0] = EMPTY;
    assertFalse(visible.getAsBoolean());
  }

  @Test public void pausedOrDismissedSessionsCanPopulateExpandedCardsWithoutReappearingInCompactQs() {
    boolean[] open = {true};
    MediaVisibility compact = new MediaVisibility(() -> open[0], () -> EXPANDED_ONLY, true);
    MediaVisibility expanded = new MediaVisibility(() -> open[0], () -> EXPANDED_ONLY, false);
    assertFalse(compact.getAsBoolean());
    assertTrue(expanded.getAsBoolean());
    open[0] = false;
    assertFalse(expanded.getAsBoolean());
  }

  @Test public void staleDeviceEntryDoesNotHideEligibleCardsAfterActualUnlock() {
    assertTrue(MediaVisibility.reconcileLockscreen(false, true, false, true, false));
    // An empty expanded list or an inactive-only compact list must stay hidden.
    assertFalse(MediaVisibility.reconcileLockscreen(false, true, false, false, false));
  }

  @Test public void actualLockStillEnforcesTheNativeMediaPrivacyPreference() {
    // DeviceEntry can also lag in the opposite direction during a real lock.
    assertFalse(MediaVisibility.reconcileLockscreen(true, false, true, true, false));
    assertTrue(MediaVisibility.reconcileLockscreen(true, false, true, true, true));
    assertFalse(MediaVisibility.reconcileLockscreen(false, false, true, false, true));
  }

  @Test public void matchingLockscreenStatesKeepTheNativeDecision() {
    assertFalse(MediaVisibility.reconcileLockscreen(false, false, false, true, true));
    assertTrue(MediaVisibility.reconcileLockscreen(true, true, true, true, true));
    assertFalse(MediaVisibility.reconcileLockscreen(false, true, true, true, false));
  }

  /** ROM MediaViewModel.getCards updates latestVersion only while its supplier is true. */
  private static final class NativeCardCache {
    private final BooleanSupplier visible;
    private List<String> latest = List.of();
    NativeCardCache(BooleanSupplier visible) { this.visible = visible; }
    List<String> cards(List<String> sessions) {
      if (visible.getAsBoolean()) latest = sessions;
      return latest;
    }
  }
}
