package dev.oos.nativepanels;

import static org.junit.Assert.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class CombinedQsRecoveryTest {
  @Test public void anUnavailableProviderCanRecoverWithoutBlockingTheInitialFactory() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    int[] reads = {0}, reloads = {0};
    recovery.start(() -> {
      if (++reads[0] < 3) return false;
      reloads[0]++;
      return true;
    });
    assertEquals(0, reads[0]);
    scheduler.drain();
    assertEquals(3, reads[0]);
    assertEquals(1, reloads[0]);
    assertEquals(List.of(500L, 1000L, 2000L), scheduler.delays);
    assertTrue(recovery.report().startsWith("complete"));
  }

  @Test public void aLockedOrOpenShadeIsRetainedAfterOneBoundedRecoveryWindow() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    int[] probes = {0};
    recovery.start(() -> { probes[0]++; return false; });
    scheduler.drain();
    assertEquals(7, probes[0]);
    assertEquals(31500L, scheduler.delays.stream().mapToLong(Long::longValue).sum());
    assertTrue(scheduler.pending.isEmpty());
    assertTrue(recovery.report().contains("timed out; retained OOS"));
  }

  @Test public void aResolvedDisabledSettingFinishesWithoutAnotherAttempt() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    int[] reads = {0};
    recovery.start(() -> { reads[0]++; return true; });
    scheduler.drain();
    assertEquals(1, reads[0]);
    assertEquals(1, scheduler.delays.size());
  }

  @Test public void aNewFactoryRejectsEvenAnAlreadyDequeuedOldCallback() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    int[] oldCalls = {0}, newCalls = {0};
    recovery.start(() -> { oldCalls[0]++; return false; });
    Runnable stale = scheduler.pending.peek();
    recovery.cancel("separate mode");
    recovery.start(() -> { newCalls[0]++; return true; });
    stale.run();
    scheduler.drain();
    assertEquals(0, oldCalls[0]);
    assertEquals(1, newCalls[0]);
  }

  @Test public void synchronousNativeReloadDoesNotRescheduleTheOldFactory() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    recovery.start(() -> {
      recovery.cancel("factory recreated");
      return true;
    });
    scheduler.drain();
    assertEquals(1, scheduler.delays.size());
    assertTrue(recovery.report().startsWith("factory recreated"));
  }

  @Test public void reentryCanInstallANewRetryWithoutTheOldCompletionOverwritingIt() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    int[] nextCalls = {0};
    recovery.start(() -> {
      recovery.start(() -> { nextCalls[0]++; return true; });
      return true;
    });
    scheduler.drain();
    assertEquals(1, nextCalls[0]);
    assertEquals(List.of(500L, 500L), scheduler.delays);
    assertTrue(recovery.report().contains("attempts=1/7"));
  }

  @Test public void aNativeReloadFailureStopsWithoutRepeatingFragmentConstruction() {
    Queue scheduler = new Queue();
    CombinedQsRecovery recovery = new CombinedQsRecovery(scheduler);
    recovery.start(() -> { throw new IllegalStateException("native fragment failed"); });
    scheduler.drain();
    assertEquals(1, scheduler.delays.size());
    assertTrue(recovery.report().startsWith("stopped: IllegalStateException"));
  }

  private static final class Queue implements CombinedQsRecovery.Scheduler {
    final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    final List<Long> delays = new ArrayList<>();
    @Override public void postDelayed(Runnable task, long delayMs) {
      delays.add(delayMs);
      pending.add(task);
    }
    @Override public void remove(Runnable task) { pending.removeIf(item -> item == task); }
    void drain() {
      int limit = 20;
      while (!pending.isEmpty()) {
        assertTrue("Recovery must terminate", limit-- > 0);
        pending.remove().run();
      }
    }
  }
}
