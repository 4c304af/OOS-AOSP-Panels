package dev.oos.nativepanels;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;

/** A temporary, low-priority service bind. It never sends a screenshot request. */
final class ScreenshotServiceWarmup {
  static final long CONNECT_TIMEOUT_MS = 4000;
  static final long IDLE_LEASE_MS = 120000;
  private final Context context;
  private final Handler main;
  private final ComponentName component;
  private Connection current;
  private String state = "idle";
  private long connectMs = -1;

  ScreenshotServiceWarmup(Context context, Handler main, ComponentName component) {
    this.context = context;
    this.main = main;
    this.component = component;
  }

  void start() {
    if (current != null) return;
    Connection connection = new Connection();
    current = connection;
    state = "binding";
    connection.attempted = true;
    try {
      boolean bound = context.bindService(new Intent().setComponent(component), connection,
          Context.BIND_AUTO_CREATE | Context.BIND_WAIVE_PRIORITY);
      if (!bound) close("unavailable");
      else if (current == connection && !connection.connected)
        main.postDelayed(connection.timeout, CONNECT_TIMEOUT_MS);
    } catch (RuntimeException unavailable) { close("bind failed: " + unavailable.getClass().getSimpleName()); }
  }

  void close(String reason) {
    Connection connection = current;
    current = null;
    state = reason;
    if (connection == null) return;
    main.removeCallbacks(connection.timeout);
    main.removeCallbacks(connection.expired);
    if (connection.attempted) {
      connection.attempted = false;
      // bindService can allocate its dispatcher even when it returns false.
      try { context.unbindService(connection); }
      catch (IllegalArgumentException ignored) { }
    }
  }

  String report() { return "warm=" + state + " warmConnectMs=" + connectMs; }

  private final class Connection implements ServiceConnection {
    final long started = SystemClock.elapsedRealtime();
    boolean attempted, connected;
    final Runnable timeout = () -> {
      if (current == this) close("connect timeout");
    };
    final Runnable expired = () -> {
      if (current == this) close("idle lease expired");
    };

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
      if (current != this) return;
      if (binder == null) { close("null binding"); return; }
      connected = true;
      main.removeCallbacks(timeout);
      connectMs = SystemClock.elapsedRealtime() - started;
      state = "ready";
      main.removeCallbacks(expired);
      main.postDelayed(expired, IDLE_LEASE_MS);
    }

    @Override public void onServiceDisconnected(ComponentName name) { lost("disconnected"); }
    @Override public void onNullBinding(ComponentName name) { lost("null binding"); }
    @Override public void onBindingDied(ComponentName name) { lost("binding died"); }

    private void lost(String reason) { if (current == this) close(reason); }
  }
}
