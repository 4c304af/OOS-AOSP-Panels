package dev.oos.nativepanels;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipData;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w400dp-mdpi")
public class ShareSheetTest {
  private final PanelApplication app = (PanelApplication)RuntimeEnvironment.getApplication();

  @Test public void onlyAndroidShareChoosersQualifyAndUriGrantsAreUntouched() {
    for (String action : List.of(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
      Intent target = new Intent(action).setType("image/png").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      target.setClipData(ClipData.newRawUri("image", Uri.parse("content://example/image")));
      Intent chooser = Intent.createChooser(target, null);
      int flags = chooser.getFlags();
      ClipData data = chooser.getClipData();
      assertFalse(ShareSheetHook.isShare(target));
      assertTrue(ShareSheetHook.isShare(chooser));
      assertSame(data, chooser.getClipData());
      assertEquals(flags, chooser.getFlags());
      assertSame(target, chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class));
    }
    assertFalse(ShareSheetHook.isShare(null));
    assertFalse(ShareSheetHook.isShare(new Intent(Intent.ACTION_CHOOSER)));
    assertFalse(ShareSheetHook.isShare(new Intent(Intent.ACTION_CHOOSER).putExtra(Intent.EXTRA_INTENT, "bad")));
    for (String action : List.of(Intent.ACTION_VIEW, Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_EDIT))
      assertFalse(ShareSheetHook.isShare(Intent.createChooser(new Intent(action), null)));
  }

  @Test public void previewOpensAChooserWithoutEnablingOrSelectingAnApp() {
    try (var screen = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      View root = screen.get().getWindow().getDecorView();
      MaterialSwitch toggle = root.findViewWithTag(CombinedQsSettings.SHARE_SHEET);
      assertFalse(toggle.isChecked());
      root.findViewWithTag("preview_" + CombinedQsSettings.SHARE_SHEET).performClick();
      Intent chooser = shadowOf(app).getNextStartedActivity();
      assertTrue(ShareSheetHook.isShare(chooser));
      Intent target = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
      assertEquals(GitHubUpdates.PROJECT_PAGE, target.getStringExtra(Intent.EXTRA_TEXT));
      assertNull(target.getComponent());
      assertNull(target.getPackage());
      assertFalse(CombinedQsSettings.enabled(app, CombinedQsSettings.SHARE_SHEET));
    }
  }

  @Test public void explicitEnableScopesOnlyTheResolverAndDoesNotRestartIt() {
    OptionalSettingsScope scope = app.shareScope();
    List<String> granted = new ArrayList<>();
    scope.bind(new OptionalSettingsScope.Backend() {
      public List<String> scope() { return granted; }
      public void request(List<String> missing, OptionalSettingsScope.Result result) {
        granted.addAll(missing);
        result.approved(missing);
      }
    });
    scope.request();
    assertTrue(granted.isEmpty());
    CombinedQsSettings.setEnabled(app, CombinedQsSettings.SHARE_SHEET, true);
    scope.refresh();
    assertEquals(OptionalSettingsScope.State.MISSING, scope.state());
    assertTrue(granted.isEmpty());
    scope.request();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    assertEquals(List.of("com.android.intentresolver"), granted);
    assertEquals(OptionalSettingsScope.State.ADDED, scope.state());
    CombinedQsSettings.setEnabled(app, CombinedQsSettings.SHARE_SHEET, false);
    scope.request();
    assertEquals(OptionalSettingsScope.State.OFF, scope.state());
  }

  @Test public void styleKeepsDrawerChildrenClickHandlersAndHostLabels() {
    Resources res = app.getResources();
    var host = new Resources(res.getAssets(), res.getDisplayMetrics(), res.getConfiguration()) {
      @Override public int getIdentifier(String name, String type, String pkg) {
        if (ShareSheetHook.PACKAGE.equals(pkg) && "id".equals(type))
          return switch (name) {
            case "content_layout" -> 101;
            case "text_preview_layout" -> 102;
            default -> 0;
          };
        return super.getIdentifier(name, type, pkg);
      }
    };
    Context context = new ContextWrapper(app) {
      @Override public Resources getResources() { return host; }
    };
    LinearLayout sheet = new LinearLayout(context);
    sheet.setId(101);
    TextView card = new TextView(context);
    card.setId(102);
    card.setText("分享");
    card.setOnClickListener(v -> v.setSelected(true));
    sheet.addView(card);
    var style = new ShareSheetStyle(context);
    style.surface(sheet);
    style.preview(sheet);
    style.preview(sheet);
    assertEquals(1, sheet.getChildCount());
    assertSame(card, sheet.getChildAt(0));
    assertEquals(20, sheet.getPaddingTop());
    LayerDrawable layers = (LayerDrawable)sheet.getBackground();
    assertEquals(64, layers.getLayerWidth(1));
    assertEquals(4, layers.getLayerHeight(1));
    assertEquals(16f, ((GradientDrawable)card.getBackground()).getCornerRadius(), 0f);
    assertEquals("分享", card.getText().toString());
    assertTrue(card.performClick());
    assertTrue(card.isSelected());
  }
}
