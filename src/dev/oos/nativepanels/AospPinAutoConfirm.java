package dev.oos.nativepanels;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Enables the retained PIN controller's own auto-confirm flow without handling input. */
final class AospPinAutoConfirm {
  private static final String KEYGUARD = "com.android.keyguard.";
  private static final String PIN_VIEW = KEYGUARD + "KeyguardPINView";
  private final PanelRuntime runtime;
  private final AospCredentialBouncer owner;
  private volatile Boolean enabled;
  private volatile Boolean knownLength;
  private boolean ready;
  private int overrides;
  private String problem = "";

  AospPinAutoConfirm(PanelRuntime runtime, AospCredentialBouncer owner) {
    this.runtime = runtime;
    this.owner = owner;
  }

  void install() throws ReflectiveOperationException {
    Class<?> type = runtime.type(KEYGUARD + "KeyguardPinViewController");
    Class<?> base = runtime.type(KEYGUARD + "KeyguardInputViewController");
    Class<?> mode = runtime.type(KEYGUARD + "KeyguardSecurityModel$SecurityMode");
    Class<?> pinView = runtime.type(PIN_VIEW);
    Field input = runtime.type("com.android.systemui.util.ViewController").getDeclaredField("mView");
    Field securityMode = base.getDeclaredField("mSecurityMode");
    Field pinLength = type.getDeclaredField("mPinLength");
    Method gate = type.getDeclaredMethod("isAutoPinConfirmEnabledInSettings");
    Method userInput = type.getDeclaredMethod("onUserInput");
    Method state = type.getDeclaredMethod("updateAutoConfirmationState");
    if (!base.isAssignableFrom(type) || !View.class.isAssignableFrom(input.getType())
        || securityMode.getType() != mode || pinLength.getType() != long.class
        || gate.getReturnType() != boolean.class || userInput.getReturnType() != void.class
        || state.getReturnType() != void.class)
      throw new NoSuchMethodException("Native PIN auto-confirm profile changed");
    input.setAccessible(true); securityMode.setAccessible(true); pinLength.setAccessible(true);
    runtime.module.hook(gate).setId("native-panels:pin-auto-confirm")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          if (ready) {
            Object controller = chain.getThisObject(), view = input.get(controller);
            if (view != null && view.getClass() == pinView
                && shouldEnable(((View) view).getContext(), securityMode.get(controller),
                    view.getClass().getName(), pinLength.getLong(controller))) {
              overrides++;
              return true;
            }
          }
          return chain.proceed();
        });
    // These callers retain input-length matching, verification, failed-attempt
    // throttling and dismissal. Only their existing UI preference gate changes.
    runtime.module.deoptimize(userInput);
    runtime.module.deoptimize(state);
    ready = true;
  }

  boolean shouldEnable(Context context, Object mode, String viewClass, long nativePinLength) {
    if (!PIN_VIEW.equals(viewClass) || !owner.ownsNativeView(mode, viewClass)) return false;
    knownLength = nativePinLength > 0;
    if (!knownLength) return false;
    if (enabled == null) {
      try {
        String key = CombinedQsSettings.AOSP_PIN_AUTO_CONFIRM;
        Bundle result = context.getContentResolver().call(CombinedQsSettings.URI, key, null, null);
        if (result != null && result.containsKey(key)) {
          enabled = result.getBoolean(key, false);
          problem = "";
        }
      } catch (RuntimeException unavailable) { problem = "settings unavailable"; }
    }
    return Boolean.TRUE.equals(enabled);
  }

  String report() {
    return "AOSP PIN auto-confirm: ready=" + ready + " enabled=" + enabled + " overrides=" + overrides
        + " nativeLengthKnown=" + knownLength
        + " error=" + (problem.isEmpty() ? "none" : problem);
  }
}
