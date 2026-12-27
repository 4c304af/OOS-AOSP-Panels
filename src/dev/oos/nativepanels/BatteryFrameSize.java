package dev.oos.nativepanels;

/** Geometry of the neutral SystemUI battery, including its cap. */
record BatteryFrameSize(float bodyWidth, float bodyHeight, float capWidth) {
  static BatteryFrameSize read(PanelRuntime r) throws ReflectiveOperationException {
    Object frame = r.type("com.android.systemui.statusbar.pipeline.battery.shared.ui.BatteryFrame").getField("INSTANCE").get(null);
    Object body = Reflect.method(frame.getClass(), "getBodyPathSpec").invoke(frame);
    Object cap = Reflect.method(frame.getClass(), "getCapPathSpec").invoke(frame);
    float bodyWidth = body.getClass().getField("viewportWidth").getFloat(body);
    float bodyHeight = body.getClass().getField("viewportHeight").getFloat(body);
    float capWidth = cap.getClass().getField("viewportWidth").getFloat(cap);
    return new BatteryFrameSize(bodyWidth, bodyHeight, capWidth);
  }

  static float scale(int signalHeight, int nativeHeight) {
    return signalHeight > 0 && nativeHeight > 0 ? signalHeight / (float)nativeHeight : 1f;
  }

  // BatteryMeasurePolicy uses the same frame in both states. Only its trailing
  // child changes from a cap to an attribution, so fit against the neutral width.
  int normalWidth(int height) {
    if (height <= 0 || bodyHeight <= 0f) return 0;
    float unit = height / bodyHeight;
    return Math.round(bodyWidth * unit) + Math.round(capWidth * unit) + Math.round(unit);
  }
}
