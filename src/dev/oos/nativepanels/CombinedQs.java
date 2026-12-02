package dev.oos.nativepanels;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class CombinedQs {
  private final PanelRuntime runtime;
  final CombinedQsExpansion expansion = new CombinedQsExpansion();
  final ShadeLayout layout;
  final CombinedEditorTiles editor;
  private final CombinedQsRecovery recovery;
  private RecoveryApi recoveryApi;
  private String recoveryReason = "not needed";
  private boolean recoveryReloading;
  // Events can precede Application.onCreate's return, when translated resources are unavailable.
  volatile int status = R.string.combined_unavailable;
  volatile String error;

  CombinedQs(PanelRuntime runtime) {
    this.runtime = runtime;
    layout = new ShadeLayout(runtime);
    editor = new CombinedEditorTiles(runtime);
    recovery = new CombinedQsRecovery(new CombinedQsRecovery.Scheduler() {
      @Override public void postDelayed(Runnable task, long delayMs) { runtime.main.postDelayed(task, delayMs); }
      @Override public void remove(Runnable task) { runtime.main.removeCallbacks(task); }
    });
  }

  void install() throws Exception {
    Class<?> host = runtime.type("com.oplus.systemui.statusbar.phone.OplusCentralSurfacesExImpl");
    Class<?> compose = runtime.type("com.android.systemui.qs.composefragment.QSFragmentCompose");
    Class<?>[] parameters = {
        runtime.type("com.android.systemui.fragments.FragmentService"),
        runtime.type("com.android.systemui.shade.NotificationShadeWindowView"), boolean.class
    };
    Method factory = host.getDeclaredMethod("createDefaultQSFragment", parameters);
    // Recovery is optional: a changed native reload API must not prevent the
    // normal factory from working on a compatible firmware.
    try { recoveryApi = new RecoveryApi(host); }
    catch (ReflectiveOperationException missing) { recoveryReason = "native reload API unavailable"; }
    Method parent = Reflect.method(host.getSuperclass(), factory.getName(), parameters);
    // Method.invoke uses virtual dispatch and would re-enter the Oplus override.
    XposedInterface.Invoker<?, Method> stock =
        runtime.module.getInvoker(parent).setType(XposedInterface.Invoker.Type.ORIGIN);
    layout.install(compose);
    expansion.install(runtime, compose);
    runtime.module.hook(factory).setId("native-panels:combined-qs")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
        .intercept(chain -> {
          recovery.cancel("factory recreated");
          recoveryReason = "not needed";
          expansion.reset();
          layout.clear();
          error = null;
          if (Boolean.TRUE.equals(chain.getArg(2))) {
            recovery.cancel("separate mode");
            status = R.string.combined_separate;
            return chain.proceed();
          }
          View window = (View) chain.getArg(1);
          Bundle settings;
          try { settings = readSettings(window); }
          catch (RuntimeException unavailable) {
            failed(unavailable);
            recoverSettings(chain.getThisObject(), window);
            return chain.proceed();
          }
          try {
            if (settings.getBoolean(CombinedQsSettings.QUERY)) {
              Object qs = stock.invokeSpecial(chain.getThisObject(), chain.getArg(0), window, false);
              if (!compose.isInstance(qs)) throw new IllegalStateException("Unexpected QS fragment: " + qs);
              layout.select((android.app.Fragment) qs);
              status = R.string.combined_selected;
              return qs;
            }
            recovery.cancel("disabled");
            status = R.string.combined_oos;
          } catch (Exception | LinkageError e) {
            // A real fragment construction failure is never retried automatically.
            failed(e);
          }
          return chain.proceed();
        });
    status = R.string.combined_waiting;
  }

  private static Bundle readSettings(View window) {
    Bundle settings = window.getContext().getContentResolver().call(
        CombinedQsSettings.URI, CombinedQsSettings.QUERY, null, null);
    if (settings == null || !settings.containsKey(CombinedQsSettings.QUERY))
      throw new IllegalStateException("No response from combined QS settings");
    return settings;
  }

  private void failed(Throwable failure) {
    status = R.string.combined_fallback;
    Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
    error = Log.getStackTraceString(cause);
    runtime.module.log(Log.WARN, "OOSNativePanels", "Combined QS factory", cause);
  }

  private void recoverSettings(Object host, View window) {
    // A native reload synchronously invokes the same factory. If the provider
    // disappears again during that call, keep its OOS result instead of opening
    // another recovery window and potentially rebuilding fragments forever.
    if (recoveryReloading) {
      recovery.cancel("stopped; retained OOS");
      recoveryReason = "settings unavailable during recovery reload";
      return;
    }
    RecoveryApi api = recoveryApi;
    if (api == null) {
      recovery.cancel("unavailable");
      recoveryReason = "native reload API unavailable";
      return;
    }
    WeakReference<Object> owner = new WeakReference<>(host);
    WeakReference<View> target = new WeakReference<>(window);
    recoveryReason = "settings unavailable";
    recovery.start(() -> {
      Object current = owner.get();
      View view = target.get();
      if (current == null || view == null) { recoveryReason = "host released"; return true; }
      Bundle settings;
      try { settings = readSettings(view); }
      catch (RuntimeException unavailable) { recoveryReason = "settings unavailable"; return false; }
      if (!settings.getBoolean(CombinedQsSettings.QUERY)) {
        status = R.string.combined_oos;
        error = null;
        recoveryReason = "disabled";
        return true;
      }
      Object central = api.central.invoke(current);
      if (central == null) { recoveryReason = "waiting for native startup"; return false; }
      Object separate = api.lazyGet.invoke(api.separate.get(central));
      if ((boolean)api.separateEnabled.invoke(separate)) { recoveryReason = "separate mode"; return true; }
      if (!view.isAttachedToWindow() || runtime.locked()
          || api.barState.getInt(central) != 0 || api.dozing.getBoolean(central)
          || (boolean)api.goingToSleep.invoke(central) || (boolean)api.keyguardShowing.invoke(central)
          || (boolean)api.shadeExpanded.invoke(api.shade.get(central))) {
        recoveryReason = "waiting for unlocked, collapsed shade";
        return false;
      }
      recoveryReason = "native reload requested";
      recoveryReloading = true;
      try {
        api.reload.invoke(central, true);
        if (status == R.string.combined_selected) {
          recovery.cancel("recovered");
          recoveryReason = "native reload complete";
        } else if (status == R.string.combined_fallback) {
          recovery.cancel("stopped; retained OOS");
          if ("not needed".equals(recoveryReason) || "native reload requested".equals(recoveryReason))
            recoveryReason = "native factory did not select AOSP";
        }
      }
      catch (ReflectiveOperationException failure) { failed(failure); throw failure; }
      finally { recoveryReloading = false; }
      return true;
    });
  }

  String recoveryReport() { return "QS settings recovery: " + recovery.report() + " reason=" + recoveryReason; }

  private final class RecoveryApi {
    final Method central, reload, lazyGet, separateEnabled, shadeExpanded, goingToSleep, keyguardShowing;
    final Field separate, shade, barState, dozing;
    RecoveryApi(Class<?> host) throws ReflectiveOperationException {
      Class<?> nativeHost = runtime.type("com.android.systemui.statusbar.phone.CentralSurfacesImpl");
      central = Reflect.method(host, "getCentralSurfaces");
      reload = Reflect.method(nativeHost, "reloadQSFragment", boolean.class);
      separate = Reflect.field(nativeHost, "mSeparateNotificationAndQS");
      shade = Reflect.field(nativeHost, "mShadeController");
      barState = Reflect.field(nativeHost, "mState");
      dozing = Reflect.field(nativeHost, "mDozing");
      lazyGet = runtime.type("dagger.Lazy").getMethod("get");
      separateEnabled = runtime.type("com.android.systemui.shade.OplusSeparateNotificationAndQSEx")
          .getMethod("enableSeparateNotificationAndQS");
      shadeExpanded = shade.getType().getMethod("isExpandedVisible");
      goingToSleep = nativeHost.getMethod("isGoingToSleep");
      keyguardShowing = nativeHost.getMethod("isKeyguardShowing");
    }
  }
}
