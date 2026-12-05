package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.TextView;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ScreenshotScopeTest {
  @Test public void scopeApprovalNeverStartsRootAndTheSeparateRestartButtonRemainsUsable() {
    PanelApplication app = (PanelApplication)RuntimeEnvironment.getApplication();
    CombinedQsSettings.setEnabled(app, CombinedQsSettings.AOSP_SCREENSHOT_MENU, false);
    OptionalSettingsScope scope = app.screenshotScope();
    FakeBackend backend = new FakeBackend();
    List<BooleanSupplier> jobs = new ArrayList<>();
    List<OptionalSettingsScope.RestartResult> results = new ArrayList<>();
    OptionalSettingsScope.Restarter restarter = (allowed, result) -> {
      jobs.add(allowed);
      results.add(result);
    };
    ReflectionHelpers.setField(scope, "restarter", restarter);
    scope.bind(backend);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity screen = controller.get();
      MaterialSwitch toggle = screen.findViewById(android.R.id.content)
          .findViewWithTag(CombinedQsSettings.AOSP_SCREENSHOT_MENU);
      toggle.performClick();
      assertEquals(List.of("com.oplus.screenshot"), backend.requested);
      assertTrue(jobs.isEmpty());
      backend.packages = List.of("com.oplus.screenshot");
      backend.result.approved(backend.packages);
      ShadowLooper.idleMainLooper();
      assertEquals(OptionalSettingsScope.State.ADDED, scope.state());
      assertTrue(jobs.isEmpty());
      TextView status = screen.findViewById(android.R.id.content).findViewWithTag("screenshot_scope_status");
      View setup = screen.findViewById(android.R.id.content).findViewWithTag("screenshot_scope_retry");
      View restart = screen.findViewById(android.R.id.content).findViewWithTag("screenshot_scope_restart");
      assertEquals(screen.getString(R.string.screenshot_scope_ready), status.getText().toString());
      assertEquals(View.GONE, setup.getVisibility());
      assertEquals(View.VISIBLE, restart.getVisibility());
      assertTrue(restart.isEnabled());
      restart.performClick();
      assertEquals(1, jobs.size());
      assertFalse(restart.isEnabled());
      results.get(0).completed(RootRestart.Result.REQUESTED);
      ShadowLooper.idleMainLooper();
      assertEquals(OptionalSettingsScope.State.READY, scope.state());
      assertEquals(View.VISIBLE, restart.getVisibility());
      assertTrue(restart.isEnabled());
      restart.performClick();
      assertEquals(2, jobs.size());
      toggle.performClick();
      assertFalse(jobs.get(1).getAsBoolean());
      assertEquals(View.GONE, status.getVisibility());
      assertEquals(View.GONE, restart.getVisibility());
    }
  }

  @Test public void reopeningAnEnabledScreenDoesNotRequestScopeOrRoot() {
    PanelApplication app = (PanelApplication)RuntimeEnvironment.getApplication();
    CombinedQsSettings.setEnabled(app, CombinedQsSettings.AOSP_SCREENSHOT_MENU, true);
    OptionalSettingsScope scope = app.screenshotScope();
    FakeBackend backend = new FakeBackend();
    backend.packages = List.of("com.oplus.screenshot");
    int[] rootRequests = {0};
    OptionalSettingsScope.Restarter restarter = (allowed, result) -> rootRequests[0]++;
    ReflectionHelpers.setField(scope, "restarter", restarter);
    scope.bind(backend);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      controller.recreate();
      ShadowLooper.idleMainLooper();
      assertNull(backend.requested);
      assertEquals(0, rootRequests[0]);
      assertEquals(OptionalSettingsScope.State.ADDED, scope.state());
      View restart = controller.get().findViewById(android.R.id.content).findViewWithTag("screenshot_scope_restart");
      assertEquals(View.VISIBLE, restart.getVisibility());
      assertTrue(restart.isEnabled());
    }
  }

  @Test public void installedPhotosIsRequestedWithoutRestartingOrClaimingItIsLoaded() {
    PanelApplication app = (PanelApplication)RuntimeEnvironment.getApplication();
    android.content.pm.PackageInfo photos = new android.content.pm.PackageInfo();
    photos.packageName = "com.google.android.apps.photos";
    photos.applicationInfo = new android.content.pm.ApplicationInfo();
    photos.applicationInfo.packageName = photos.packageName;
    org.robolectric.Shadows.shadowOf(app.getPackageManager()).installPackage(photos);
    CombinedQsSettings.setEnabled(app, CombinedQsSettings.AOSP_SCREENSHOT_MENU, true);
    OptionalSettingsScope scope = app.screenshotScope();
    FakeBackend backend = new FakeBackend();
    backend.packages = List.of("com.oplus.screenshot");
    int[] restarts = {0};
    ReflectionHelpers.setField(scope, "restarter", (OptionalSettingsScope.Restarter)
        (allowed, result) -> restarts[0]++);
    scope.bind(backend);
    scope.request();
    assertEquals(List.of(photos.packageName), backend.requested);
    backend.result.approved(backend.requested);
    ShadowLooper.idleMainLooper();
    assertEquals(OptionalSettingsScope.State.MISSING, scope.state());
    assertEquals(0, restarts[0]);
    scope.request();
    backend.packages = List.of("com.oplus.screenshot", photos.packageName);
    backend.result.approved(backend.requested);
    ShadowLooper.idleMainLooper();
    assertEquals(OptionalSettingsScope.State.ADDED, scope.state());
    assertEquals(0, restarts[0]);
  }

  private static final class FakeBackend implements OptionalSettingsScope.Backend {
    List<String> packages = List.of(), requested;
    OptionalSettingsScope.Result result;
    @Override public List<String> scope() { return packages; }
    @Override public void request(List<String> packages, OptionalSettingsScope.Result result) {
      requested = packages;
      this.result = result;
    }
  }
}
