package dev.oos.nativepanels;

import static org.junit.Assert.assertEquals;
import android.graphics.RectF;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StatusBatterySizeTest {
  @Test public void chargingAddsWidthWithoutReducingTheBodyAtDifferentDisplaySizes() {
    for (int height : new int[]{13, 26, 39, 52}) {
      int neutral = new BatteryFrameSize(24f, 13f, 1.5f).normalWidth(height);
      assertEquals(0, HomeStatusBattery.extraWidth(neutral, neutral, neutral + 3));
      assertEquals(7, HomeStatusBattery.extraWidth(neutral + 7, neutral, neutral + 3));
      assertEquals(10, HomeStatusBattery.extraWidth(neutral + 7, neutral, neutral - 3));
      assertEquals(height, 39 * BatteryFrameSize.scale(height, 39), .0001f);
    }
  }

  @Test public void keepNeutralBodyCenteredOrExtendTowardsThePercent() {
    RectF slot = new RectF(10, 0, 40, 13);
    assertEquals(12f, HomeStatusBattery.batteryLeft(slot, 26, 33, false), 0f);
    assertEquals(5f, HomeStatusBattery.batteryLeft(slot, 26, 33, true), 0f);
    assertEquals(10f, HomeStatusBattery.batteryLeft(slot, 36, 42, false), 0f);
    assertEquals(-2f, HomeStatusBattery.batteryLeft(slot, 36, 42, true), 0f);
    assertEquals(1f, BatteryFrameSize.scale(0, 39), 0f);
  }
}
