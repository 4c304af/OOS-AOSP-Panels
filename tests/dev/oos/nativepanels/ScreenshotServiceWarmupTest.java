package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@LooperMode(LooperMode.Mode.PAUSED)
public class ScreenshotServiceWarmupTest {
  private static final ComponentName NATIVE = new ComponentName("com.android.systemui",
      "com.android.systemui.screenshot.TakeScreenshotService");
  private FakeContext context;
  private ScreenshotServiceWarmup warmup;

  @Before public void setUp() {
    context = new FakeContext(RuntimeEnvironment.getApplication());
    warmup = new ScreenshotServiceWarmup(context, new Handler(Looper.getMainLooper()), NATIVE);
  }

  @Test public void prewarmingNeverCapturesAndItsIdleLeaseDoesNotKeepTheServiceBoundForever() {
    warmup.start();
    warmup.start();
    assertEquals(1, context.connections.size());
    assertEquals(Context.BIND_AUTO_CREATE | Context.BIND_WAIVE_PRIORITY, context.flags);
    idle(700);
    context.last().onServiceConnected(NATIVE, context.nativeBinder);
    assertTrue(warmup.report().contains("warm=ready"));
    assertTrue(warmup.report().contains("warmConnectMs=700"));
    idle(ScreenshotServiceWarmup.CONNECT_TIMEOUT_MS);
    assertEquals(0, context.unbound.size());
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS - ScreenshotServiceWarmup.CONNECT_TIMEOUT_MS);
    assertEquals(1, context.unbound.size());
    assertTrue(context.active.isEmpty());
    assertTrue(warmup.report().contains("idle lease expired"));
    assertEquals("No screenshot Messenger or Binder transaction may be sent by a warm bind", 0,
        context.nativeBinder.transactions);
    assertEquals(1, context.connections.size());
  }

  @Test public void aTimedOutConnectionCannotBecomeReadyWhenItsCallbackArrivesLate() {
    warmup.start();
    ServiceConnection old = context.last();
    idle(ScreenshotServiceWarmup.CONNECT_TIMEOUT_MS);
    assertEquals(List.of(old), context.unbound);
    old.onServiceConnected(NATIVE, context.nativeBinder);
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS);
    assertTrue(warmup.report().contains("connect timeout"));
    assertEquals(1, context.unbound.size());
    assertEquals(1, context.connections.size());
  }

  @Test public void disablingOrScreenOffImmediatelyReleasesTheIdleBindAndCancelsTimers() {
    warmup.start();
    context.last().onServiceConnected(NATIVE, context.nativeBinder);
    warmup.close("disabled");
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS + 1000);
    assertTrue(context.active.isEmpty());
    assertEquals(1, context.unbound.size());
    assertTrue(warmup.report().contains("warm=disabled"));
    assertEquals(1, context.connections.size());
  }

  @Test public void aDeadServiceIsUnboundWithoutAnAutomaticRestartAndOldCallbacksCannotCloseANewBind() {
    warmup.start();
    ServiceConnection old = context.last();
    old.onServiceConnected(NATIVE, context.nativeBinder);
    old.onServiceDisconnected(NATIVE);
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS);
    assertEquals(1, context.connections.size());
    assertTrue(context.active.isEmpty());
    warmup.start(); // A later screen-on/user request can explicitly warm again.
    ServiceConnection replacement = context.last();
    old.onBindingDied(NATIVE);
    old.onNullBinding(NATIVE);
    assertTrue(context.active.contains(replacement));
    replacement.onServiceConnected(NATIVE, context.nativeBinder);
    warmup.close("screen off");
    assertEquals(List.of(old, replacement), context.unbound);
  }

  @Test public void aRejectedOrThrowingBindStillReleasesItsAllocatedDispatcher() {
    context.bindResult = false;
    warmup.start();
    assertTrue(context.active.isEmpty());
    assertEquals(1, context.unbound.size());
    assertTrue(warmup.report().contains("unavailable"));
    context.bindResult = true;
    context.throwBinding = true;
    warmup.start();
    assertTrue(context.active.isEmpty());
    assertEquals(2, context.unbound.size());
    assertTrue(warmup.report().contains("bind failed: SecurityException"));
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS);
    assertEquals(2, context.connections.size());
  }

  @Test public void cancellingBeforeConnectionPreventsLateCallbacksAndDuplicateUnbinds() {
    warmup.start();
    ServiceConnection old = context.last();
    warmup.close("screen off");
    old.onServiceConnected(NATIVE, context.nativeBinder);
    old.onBindingDied(NATIVE);
    warmup.close("disabled");
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS);
    assertEquals(List.of(old), context.unbound);
    assertTrue(context.active.isEmpty());
  }

  @Test public void aSynchronousConnectionDoesNotAccidentallyAcquireAConnectTimeout() {
    context.synchronous = true;
    warmup.start();
    idle(ScreenshotServiceWarmup.CONNECT_TIMEOUT_MS);
    assertTrue(warmup.report().contains("warm=ready"));
    assertEquals(0, context.unbound.size());
    idle(ScreenshotServiceWarmup.IDLE_LEASE_MS - ScreenshotServiceWarmup.CONNECT_TIMEOUT_MS);
    assertEquals(1, context.unbound.size());
    assertTrue(context.active.isEmpty());
  }

  private static void idle(long millis) {
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
  }

  private static final class NativeBinder extends Binder {
    int transactions;
    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
      transactions++;
      return false;
    }
  }

  private static final class FakeContext extends ContextWrapper {
    final List<ServiceConnection> connections = new ArrayList<>();
    final List<ServiceConnection> unbound = new ArrayList<>();
    final Set<ServiceConnection> active = new HashSet<>();
    final NativeBinder nativeBinder = new NativeBinder();
    boolean bindResult = true, throwBinding, synchronous;
    int flags;
    FakeContext(Context base) { super(base); }
    ServiceConnection last() { return connections.get(connections.size() - 1); }
    @Override public boolean bindService(Intent intent, ServiceConnection connection, int flags) {
      assertEquals(NATIVE, intent.getComponent());
      this.flags = flags;
      connections.add(connection);
      active.add(connection); // Dispatchers can exist even after a failed bind.
      if (throwBinding) throw new SecurityException("service unavailable");
      if (synchronous) connection.onServiceConnected(NATIVE, nativeBinder);
      return bindResult;
    }
    @Override public void unbindService(ServiceConnection connection) {
      assertTrue("A bind must only be released once", active.remove(connection));
      unbound.add(connection);
    }
  }
}
