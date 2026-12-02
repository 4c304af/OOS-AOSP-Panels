package dev.oos.nativepanels;

/** One bounded recovery window for a settings read; a new factory invalidates old work. */
final class CombinedQsRecovery {
  interface Scheduler {
    void postDelayed(Runnable task, long delayMs);
    void remove(Runnable task);
  }

  interface Attempt { boolean complete() throws Exception; }

  private static final long[] DELAYS_MS = {500, 1000, 2000, 4000, 8000, 8000, 8000};
  private final Scheduler scheduler;
  private Task pending;
  private int attempts;
  private String state = "not needed";

  CombinedQsRecovery(Scheduler scheduler) { this.scheduler = scheduler; }

  void start(Attempt attempt) {
    cancel("superseded");
    attempts = 0;
    state = "waiting";
    pending = new Task(attempt);
    scheduler.postDelayed(pending, DELAYS_MS[0]);
  }

  void cancel(String reason) {
    if (pending != null) scheduler.remove(pending);
    pending = null;
    state = reason;
  }

  String report() { return state + " attempts=" + attempts + "/" + DELAYS_MS.length; }

  private final class Task implements Runnable {
    private final Attempt attempt;
    Task(Attempt attempt) { this.attempt = attempt; }

    @Override public void run() {
      if (pending != this) return;
      attempts++;
      try {
        boolean done = attempt.complete();
        // reloadQSFragment synchronously re-enters the factory, which cancels
        // this task and can install a different one. Never overwrite that task.
        if (pending != this) return;
        if (done) { pending = null; state = "complete"; return; }
      } catch (Exception | LinkageError failure) {
        if (pending != this) return;
        pending = null;
        state = "stopped: " + failure.getClass().getSimpleName();
        return;
      }
      if (attempts >= DELAYS_MS.length) {
        pending = null;
        state = "timed out; retained OOS";
      } else scheduler.postDelayed(this, DELAYS_MS[attempts]);
    }
  }
}
