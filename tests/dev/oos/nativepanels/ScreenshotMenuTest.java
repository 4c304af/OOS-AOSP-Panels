package dev.oos.nativepanels;

import static org.junit.Assert.*;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ScreenshotMenuTest {
  @Test public void aLateCommitIsRejectedBeforeTheBroadcastCanTimeOutAndRestoreOos() {
    long sentAt = 40000;
    long deadline = sentAt + 8000;
    assertTrue(ScreenshotMenu.commitBeforeDeadline(deadline, sentAt));
    assertTrue(ScreenshotMenu.commitBeforeDeadline(deadline, deadline - 1));
    assertFalse(ScreenshotMenu.commitBeforeDeadline(deadline, deadline));
    assertFalse(ScreenshotMenu.commitBeforeDeadline(deadline, sentAt + 10000));
    assertFalse(ScreenshotMenu.commitBeforeDeadline(0, sentAt));
    assertFalse(ScreenshotMenu.commitBeforeDeadline(sentAt + 9000, sentAt));
  }

  @Test public void timedOutPreparationCannotCaptureWhenTheServiceArrivesLate() {
    ScreenshotMenu.Handoff request = new ScreenshotMenu.Handoff(10145);
    assertFalse(request.commit(10145));
    request.finish();
    assertFalse(request.ready());
    assertFalse(request.commit(10145));
  }

  @Test public void onlyThePreparingOwnerCanCommitAndDuplicateDeliveryDoesNotCaptureTwice() {
    ScreenshotMenu.Handoff request = new ScreenshotMenu.Handoff(10145);
    assertTrue(request.ready());
    assertFalse(request.commit(10999));
    assertTrue(request.commit(10145));
    assertFalse(request.commit(10145));
    request.finish();
    assertFalse(request.commit(10145));
  }

  @Test public void fullCaptureSourcesUseNativeShelfWhileSelectionAndExistingImagesKeepOosHandling() {
    assertTrue(ScreenshotMenu.fullScreen(null));
    for (String source : new String[]{"KeyPress", "ThreeFingers", "AssistantBall", "systemQuickTileScreenshotIn", "systemQuickTileScreenshotOut"}) {
      Bundle extras = new Bundle(); extras.putString("screenshot_source", source);
      assertTrue(source, ScreenshotMenu.fullScreen(extras));
    }
    for (String source : new String[]{"systemQuickTileArea", "systemQuickTileLongshot", "PartialScreenshot", "QuickEditor_pencil", "region", "scroll"}) {
      Bundle extras = new Bundle(); extras.putString("screenshot_source", source);
      assertFalse(source, ScreenshotMenu.fullScreen(extras));
    }
    Bundle savedImage = new Bundle(); savedImage.putString("specifyUri", "content://media/external/images/media/12");
    assertFalse(ScreenshotMenu.fullScreen(savedImage));
  }
}
