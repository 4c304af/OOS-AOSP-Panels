package dev.oos.nativepanels;

import android.app.BroadcastOptions;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcelable;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Routes full-screen OOS captures to the ROM's original AOSP screenshot shelf. */
final class ScreenshotMenu {
  private static final java.util.concurrent.atomic.AtomicInteger diagnostics = new java.util.concurrent.atomic.AtomicInteger();
  private static void diagnostic(String message) {
    if (diagnostics.getAndIncrement() < 30) Log.i("OOSNativePanels", message);
  }
  static final String PACKAGE = "com.oplus.screenshot";
  static final String PREPARE = BuildConfig.APPLICATION_ID + ".SCREENSHOT.PREPARE." + BuildConfig.SYSTEM_UI_REVISION;
  static final String COMMIT = BuildConfig.APPLICATION_ID + ".SCREENSHOT.COMMIT." + BuildConfig.SYSTEM_UI_REVISION;
  private static final ComponentName NATIVE = new ComponentName("com.android.systemui",
      "com.android.systemui.screenshot.TakeScreenshotService");
  private final PanelRuntime runtime;
  private final Map<String, Session> pending = new HashMap<>();
  private Context context;
  private Constructor<?> requestBuilder;
  private Method build;
  private boolean registered, enabled;
  private ScreenshotServiceWarmup warmup;
  private long lastPrepareMs = -1;
  private int captures, saved, failed;
  private String state = "not attached";

  ScreenshotMenu(PanelRuntime runtime) { this.runtime = runtime; }

  void install() throws ReflectiveOperationException {
    Class<?> builder = runtime.type("com.android.internal.util.ScreenshotRequest$Builder");
    requestBuilder = builder.getConstructor(int.class, int.class);
    build = builder.getMethod("build");
    runtime.type(NATIVE.getClassName()).getDeclaredMethod("onBind", Intent.class);
    state = "native service verified";
  }

  void attach(Context host) {
    if (registered || requestBuilder == null) return;
    context = host;
    enabled = setting(host, CombinedQsSettings.URI);
    IntentFilter filter = new IntentFilter(PREPARE);
    filter.addAction(COMMIT);
    try { host.registerReceiver(new BroadcastReceiver() {
      @Override public void onReceive(Context ignored, Intent intent) {
        int sender = getSentFromUid();
        setResultCode(0);
        // The module provider may be unavailable briefly during an APK update.
        // Re-read only for the real OEM screenshot UID, on both protocol phases,
        // so that one failed startup read cannot disable screenshots permanently.
        if (!refreshEnabled(host, sender)) return;
        diagnostic("Screenshot bridge " + (PREPARE.equals(intent.getAction()) ? "PREPARE" : "COMMIT")
            + " uid=" + sender + " enabled=" + enabled);
        String id = intent.getStringExtra("request");
        if (id == null || id.length() > 100) return;
        if (PREPARE.equals(intent.getAction())) {
          if (pending.containsKey(id) || pending.size() >= 4) return;
          try {
            Parcelable request = (Parcelable)build.invoke(requestBuilder.newInstance(1,
                intent.getIntExtra("source", 5)));
            Session session = new Session(id, sender, request, goAsync());
            pending.put(id, session);
            session.bind();
          } catch (Throwable failure) { fail(failure); }
        } else if (COMMIT.equals(intent.getAction())) {
          Session session = pending.get(id);
          if (!commitBeforeDeadline(intent.getLongExtra("deadline", 0), SystemClock.elapsedRealtime())) {
            if (session != null) session.close();
            setResultCode(0);
          } else setResultCode(session != null && session.commit(sender) ? 1 : 0);
        }
      }
    }, filter, null, runtime.main, Context.RECEIVER_EXPORTED);
      registered = true;
      state = enabled ? "ready" : "disabled";
    } catch (RuntimeException failure) { fail(failure); }
    if (registered) {
      try { installWarmup(host); }
      catch (RuntimeException unavailable) {
        if (warmup != null) warmup.close("setup unavailable");
        runtime.module.log(Log.WARN, "OOSNativePanels", "Optional screenshot warmup", unavailable);
      }
    }
  }

  private void installWarmup(Context host) {
    warmup = new ScreenshotServiceWarmup(host, runtime.main, NATIVE);
    host.getContentResolver().registerContentObserver(CombinedQsSettings.SCREENSHOT_URI, false,
        new ContentObserver(runtime.main) {
          @Override public void onChange(boolean selfChange) { refreshWarmup(); }
        });
    IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
    screen.addAction(Intent.ACTION_SCREEN_OFF);
    screen.addAction(Intent.ACTION_USER_UNLOCKED);
    host.registerReceiver(new BroadcastReceiver() {
      @Override public void onReceive(Context ignored, Intent intent) {
        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
          if (pending.isEmpty()) warmup.close("screen off");
        } else refreshWarmup();
      }
    }, screen, null, runtime.main, Context.RECEIVER_NOT_EXPORTED);
    // Let SystemUI finish its own startup. Binding initializes the separate
    // native screenshot process but does not capture, save, or show anything.
    runtime.main.post(this::refreshWarmup);
  }

  private boolean interactive() {
    PowerManager power = context.getSystemService(PowerManager.class);
    return power == null || power.isInteractive();
  }

  private void refreshWarmup() {
    enabled = setting(context, CombinedQsSettings.URI);
    if (!enabled) warmup.close("disabled or settings unavailable");
    else if (interactive()) warmup.start();
    else if (pending.isEmpty()) warmup.close("screen off");
  }

  boolean refreshEnabled(Context host, int sender) {
    if (!allowedSender(host, sender)) return false;
    enabled = setting(host, CombinedQsSettings.URI);
    if (!enabled && warmup != null) warmup.close("disabled or settings unavailable");
    state = enabled ? "ready" : "disabled or settings unavailable";
    return enabled;
  }

  static boolean allowedSender(Context context, int uid) {
    if (uid < 0) return false;
    try {
      ApplicationInfo app = context.getPackageManager().getApplicationInfo(PACKAGE, 0);
      return app.uid == uid && (app.flags
          & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    } catch (PackageManager.NameNotFoundException missing) { return false; }
  }

  private static boolean setting(Context context, android.net.Uri uri) {
    try {
      String key = CombinedQsSettings.AOSP_SCREENSHOT_MENU;
      Bundle values = context.getContentResolver().call(uri, key, null, null);
      return values != null && values.getBoolean(key, false);
    } catch (RuntimeException unavailable) {
      diagnostic("Screenshot setting unavailable: " + unavailable.getClass().getSimpleName());
      return false;
    }
  }

  static boolean fullScreen(Bundle extras) {
    if (extras == null) return true;
    if (extras.containsKey("specifyUri")) return false;
    String source = extras.getString("screenshot_source", "").toLowerCase(Locale.ROOT);
    return !(source.contains("area") || source.contains("partial") || source.contains("region")
        || source.contains("longshot") || source.contains("scroll") || source.contains("editor")
        || source.contains("pencil") || source.contains("crop"));
  }

  static int source(Bundle extras) {
    String source = extras == null ? "" : extras.getString("screenshot_source", "");
    if (source.startsWith("systemQuickTile")) return 0;
    if (source.toLowerCase(Locale.ROOT).contains("key")) return 1;
    return 5;
  }

  static boolean commitBeforeDeadline(long deadline, long now) {
    return deadline > now && deadline - now <= 8000;
  }

  static void installOem(ModuleEntry module, ClassLoader loader) throws ReflectiveOperationException {
    Class<?> binder = Class.forName("com.oplus.screenshot.service.ScreenshotService$ScreenshotServiceBinder", false, loader);
    Class<?> callback = Class.forName("com.oplus.screenshot.IOplusScreenshotCallback2", false, loader);
    // Hook the Binder entry, before ART can inline the private worker helper.
    Method start = Reflect.method(binder, "startWithExtras", callback, Bundle.class);
    Method service = binder.getMethod("getService");
    Method stop = callback.getMethod("stop");
    var original = module.getInvoker(start).setType(XposedInterface.Invoker.Type.ORIGIN);
    Handler main = new Handler(Looper.getMainLooper());
    module.hook(start).setId("native-panels:aosp-screenshot-handoff")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          Service host = (Service)service.invoke(chain.getThisObject());
          Bundle extras = (Bundle)chain.getArg(1);
          boolean full = fullScreen(extras);
          // Binder invokes this method with the screenshot manager's identity.
          // Provider and broadcast calls must use the screenshot app's own UID.
          long identity = Binder.clearCallingIdentity();
          try {
            boolean selected = setting(host, CombinedQsSettings.SCREENSHOT_URI);
            diagnostic("Screenshot OEM entry " + BuildConfig.VERSION_NAME + " full=" + full + " enabled=" + selected);
            if (full && selected) {
              Object target = chain.getThisObject();
              Object[] args = chain.getArgs().toArray();
              if (extras != null) args[1] = new Bundle(extras);
              String id = UUID.randomUUID().toString();
              Runnable fallback = () -> {
                // The public OEM entry posts its own request to WORKER.
                try { original.invoke(target, args); }
                catch (Throwable failure) { module.log(Log.ERROR, "OOSNativePanels", "Screenshot OEM fallback", failure); }
              };
              Intent prepare = new Intent(PREPARE).setPackage("com.android.systemui")
                  .putExtra("request", id).putExtra("source", source(extras));
              Bundle options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle();
              // PREPARE never captures. Even a late response after a broadcast timeout
              // can only bind a service; only this successful result sends COMMIT.
              host.sendOrderedBroadcast(prepare, null, options, new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                  diagnostic("Screenshot PREPARE result=" + getResultCode());
                  if (getResultCode() == 1) {
                    Intent commit = new Intent(COMMIT).setPackage("com.android.systemui").putExtra("request", id)
                        .putExtra("deadline", SystemClock.elapsedRealtime() + 8000);
                    // Preparation may have expired while this result waited in the
                    // OEM main queue. Only a successful native send accepts capture.
                    host.sendOrderedBroadcast(commit, null, options, new BroadcastReceiver() {
                      @Override public void onReceive(Context context, Intent intent) {
                        diagnostic("Screenshot COMMIT result=" + getResultCode());
                        if (getResultCode() != 1) { fallback.run(); return; }
                        try { if (args[0] != null) Reflect.invoke(stop, args[0]); }
                        catch (Throwable failure) { module.log(Log.WARN, "OOSNativePanels", "Screenshot OEM callback cleanup", failure); }
                      }
                    }, main, 0, null, null);
                  } else fallback.run();
                }
              }, main, 0, null, null);
              return null;
            }
          } finally { Binder.restoreCallingIdentity(identity); }
          return chain.proceed();
        });
    module.deoptimize(start);
    diagnostic("Screenshot OEM hook installed " + BuildConfig.VERSION_NAME);
  }

  /** A prepared request cannot capture until a matching owner explicitly commits it. */
  static final class Handoff {
    private final int owner;
    private boolean ready, finished, committed;
    Handoff(int owner) { this.owner = owner; }
    boolean ready() { if (finished) return false; ready = true; return true; }
    boolean commit(int sender) {
      if (!ready || finished || committed || sender != owner) return false;
      committed = true;
      return true;
    }
    void finish() { finished = true; }
  }

  private final class Session implements ServiceConnection {
    final long started = SystemClock.elapsedRealtime();
    final String id;
    final Parcelable request;
    final Handoff handoff;
    BroadcastReceiver.PendingResult reply;
    Messenger service;
    boolean bound, completed;
    final Runnable prepareTimeout = () -> close();
    final Runnable abandonTimeout = () -> close();
    final Messenger result = new Messenger(new Handler(Looper.getMainLooper(), message -> {
      if (message.what == 1) {
        if (message.obj != null) saved++; else failed++;
      } else if (message.what == 2) { completed = true; close(); }
      return true;
    }));

    Session(String id, int owner, Parcelable request, BroadcastReceiver.PendingResult reply) {
      this.id = id;
      this.request = request;
      this.reply = reply;
      handoff = new Handoff(owner);
    }

    void bind() {
      try {
        bound = context.bindService(new Intent().setComponent(NATIVE), this, Context.BIND_AUTO_CREATE);
        if (!bound) close();
        else runtime.main.postDelayed(prepareTimeout, 4000);
      } catch (RuntimeException failure) { fail(failure); close(); }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
      runtime.main.removeCallbacks(prepareTimeout);
      if (!handoff.ready()) { close(); return; }
      service = new Messenger(binder);
      // This capture owns its independent bind now. Releasing the speculative
      // connection cannot invoke native onUnbind/removeWindows underneath it.
      if (warmup != null) warmup.close("capture owns service");
      lastPrepareMs = SystemClock.elapsedRealtime() - started;
      diagnostic("Screenshot native service connected in " + lastPrepareMs + "ms");
      if (reply != null) {
        reply.setResultCode(1);
        reply.finish();
        reply = null;
      }
      runtime.main.postDelayed(abandonTimeout, 3000);
    }

    boolean commit(int sender) {
      if (!handoff.commit(sender)) return false;
      runtime.main.removeCallbacks(abandonTimeout);
      try {
        Message message = Message.obtain(null, 0, request);
        message.replyTo = result;
        service.send(message);
      } catch (Exception failure) { fail(failure); close(); return false; }
      captures++;
      diagnostic("Screenshot native request accepted");
      state = "native AOSP shelf requested";
      // Keep the service bound until its native PROCESS_COMPLETE response so
      // preview, edit, share and native scroll capture remain alive.
      runtime.main.postDelayed(abandonTimeout, 120000);
      return true;
    }

    @Override public void onServiceDisconnected(ComponentName name) { close(); }
    @Override public void onNullBinding(ComponentName name) { close(); }
    @Override public void onBindingDied(ComponentName name) { close(); }

    void close() {
      handoff.finish();
      runtime.main.removeCallbacks(prepareTimeout);
      runtime.main.removeCallbacks(abandonTimeout);
      pending.remove(id, this);
      if (reply != null) { reply.setResultCode(0); reply.finish(); reply = null; }
      if (bound) {
        // Keep a completed capture's process warm for the next capture, while
        // the real session still owns its bind. Never restart after a failed
        // prepare, a disabled setting, or an off-screen session.
        if (warmup != null && pending.isEmpty()) {
          if (completed && enabled && interactive()) warmup.start();
          else if (!interactive()) warmup.close("screen off");
        }
        bound = false;
        try { context.unbindService(this); }
        catch (IllegalArgumentException ignored) {}
      }
    }
  }

  private void fail(Throwable failure) {
    failed++;
    state = failure.getClass().getSimpleName() + ": " + failure.getMessage();
    runtime.module.log(Log.WARN, "OOSNativePanels", "AOSP screenshot menu", failure);
  }

  String report() {
    return "AOSP screenshot: enabled=" + enabled + " state=" + state + " active=" + pending.size()
        + " captures/saved/failed=" + captures + "/" + saved + "/" + failed
        + " lastPrepareMs=" + lastPrepareMs
        + (warmup == null ? "" : " " + warmup.report());
  }
}
