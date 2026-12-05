package dev.oos.nativepanels;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowContentResolver;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PhotosEditorQualityTest {
  private static final Uri ORIGINAL = Uri.parse("content://media/external/images/media/8445");
  private static final Uri OTHER = Uri.parse("content://media/external/images/media/8446");
  private FakeProvider provider;
  private Context photos;

  @Before public void setup() {
    Context app = RuntimeEnvironment.getApplication();
    photos = new ContextWrapper(app) {
      @Override public String getPackageName() { return PhotosEditorQuality.PACKAGE; }
    };
    provider = new FakeProvider();
    ProviderInfo providerInfo = new ProviderInfo();
    providerInfo.authority = "media;" + CombinedQsSettings.SCREENSHOT_URI.getAuthority();
    provider.attachInfo(app, providerInfo);
    ShadowContentResolver.registerProviderInternal("media", provider);
    ShadowContentResolver.registerProviderInternal(CombinedQsSettings.SCREENSHOT_URI.getAuthority(), provider);
    ShadowBuild.setModel("PLK110");
    PackageInfo info = new PackageInfo();
    info.packageName = PhotosEditorQuality.PACKAGE;
    info.versionName = PhotosEditorQuality.VERSION;
    info.applicationInfo = new ApplicationInfo();
    info.applicationInfo.packageName = info.packageName;
    Shadows.shadowOf(app.getPackageManager()).installPackage(info);
  }

  @Test public void acceptsOnlyTheObservedOriginalWrapperAndSingleExternalImageRows() {
    assertEquals(ORIGINAL, PhotosEditorQuality.originalMediaUri(ORIGINAL));
    assertEquals(ORIGINAL, PhotosEditorQuality.originalMediaUri(wrapped(ORIGINAL, "ORIGINAL", "NONE")));
    assertNull(PhotosEditorQuality.originalMediaUri(wrapped(ORIGINAL, "THUMBNAIL", "NONE")));
    assertNull(PhotosEditorQuality.originalMediaUri(wrapped(ORIGINAL, "ORIGINAL", "EDITED")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse("content://media/external/images/media")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse("content://media/external/video/media/8445")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse("content://media/internal/images/media/8445")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse("content://media/external/images/media/0")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse("content://media/external/images/media/08445")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse(ORIGINAL + "?width=100")));
    assertNull(PhotosEditorQuality.originalMediaUri(Uri.parse(ORIGINAL + "#preview")));
    assertNull(PhotosEditorQuality.originalMediaUri(wrapped(wrapped(ORIGINAL, "ORIGINAL", "NONE"), "ORIGINAL", "NONE")));
    assertNull(PhotosEditorQuality.originalMediaUri(wrapped(Uri.parse("file:///sdcard/Pictures/Screenshots/a.png"), "ORIGINAL", "NONE")));
    assertNull(PhotosEditorQuality.originalMediaUri(null));
  }

  @Test public void pixelsOwnerPathMimeAndPublicationStateAreAllRequired() {
    assertTrue(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 1272, 2772, 0, 0));
    assertTrue(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 2000, 3000, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 1000, 1500, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 2000, 3001, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 0, 2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", -1272, -2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots-copy/", "com.android.systemui", "image/png", 1272, 2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.example.camera", "image/png", 1272, 2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", null, "image/png", 1272, 2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/jpeg", 1272, 2772, 0, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 1272, 2772, 1, 0));
    assertFalse(eligible("Pictures/Screenshots/", "com.android.systemui", "image/png", 1272, 2772, 0, 1));
  }

  @Test public void aRealMediaRowMustBeUniqueCompleteAndHaveTheRequestedId() {
    PhotosEditorQuality.Media media = PhotosEditorQuality.readMedia(photos, wrapped(ORIGINAL, "ORIGINAL", "NONE"));
    assertNotNull(media);
    assertEquals(1272, media.width);
    assertEquals(2772, media.height);
    assertEquals(ORIGINAL, media.uri);
    assertEquals(1, provider.queries);
    provider.id = 8446;
    assertNull(PhotosEditorQuality.readMedia(photos, ORIGINAL));
    provider.id = 8445;
    provider.rows = 2;
    assertNull(PhotosEditorQuality.readMedia(photos, ORIGINAL));
    provider.rows = 1;
    provider.nullColumn = "is_pending";
    assertNull(PhotosEditorQuality.readMedia(photos, ORIGINAL));
    provider.nullColumn = null;
    provider.omitColumn = "owner_package_name";
    assertNull(PhotosEditorQuality.readMedia(photos, ORIGINAL));
    provider.omitColumn = null;
    provider.denied = true;
    assertNull(PhotosEditorQuality.readMedia(photos, ORIGINAL));
  }

  @Test public void settingsFailuresDisableTheFixAndOnlyTheScreenshotBooleanIsRead() {
    assertTrue(PhotosEditorQuality.enabled(photos));
    assertEquals(CombinedQsSettings.AOSP_SCREENSHOT_MENU, provider.lastMethod);
    provider.enabled = false;
    assertFalse(PhotosEditorQuality.enabled(photos));
    provider.enabled = true;
    provider.emptySetting = true;
    assertFalse(PhotosEditorQuality.enabled(photos));
    provider.emptySetting = false;
    provider.denied = true;
    assertFalse(PhotosEditorQuality.enabled(photos));
    assertFalse(PhotosEditorQuality.enabled(null));
  }

  @Test public void onlyTheCurrentVerifiedEditorImageCanRequestFullSizeAndSaveLoadsAreUntouched() {
    PhotosEditorQuality quality = new PhotosEditorQuality(null);
    Activity editor = Robolectric.buildActivity(Editor.class, new Intent().setData(wrapped(ORIGINAL, "ORIGINAL", "NONE")))
        .create().get();
    assertNull(quality.select(photos, ORIGINAL, false));
    quality.begin(editor); // Session is available before the activity's first onResume.
    assertNotNull(quality.select(photos, ORIGINAL, false));
    assertNull(quality.select(photos, ORIGINAL, true));
    assertNull(quality.select(photos, OTHER, false));
    assertNull(quality.select(photos, null, false));
    editor.setIntent(new Intent().setData(OTHER));
    assertNull(quality.select(photos, ORIGINAL, false));
    editor.setIntent(new Intent().setData(ORIGINAL));
    provider.owner = "com.example.camera";
    assertNull(quality.select(photos, ORIGINAL, false));
    provider.owner = "com.android.systemui";
    provider.enabled = false;
    assertNull(quality.select(photos, ORIGINAL, false));
    provider.enabled = true;
    assertNotNull(quality.select(photos, ORIGINAL, false));
    quality.end(editor);
    assertNull(quality.select(photos, ORIGINAL, false));
  }

  @Test public void exactModelPackageAndVersionAreRequired() {
    assertTrue(PhotosEditorQuality.supported("PLK110", PhotosEditorQuality.PACKAGE, PhotosEditorQuality.VERSION));
    assertFalse(PhotosEditorQuality.supported("PLK110", PhotosEditorQuality.PACKAGE, "8.2.2.1030128190"));
    assertFalse(PhotosEditorQuality.supported("OTHER", PhotosEditorQuality.PACKAGE, PhotosEditorQuality.VERSION));
    assertFalse(PhotosEditorQuality.supported("PLK110", "com.example.photos", PhotosEditorQuality.VERSION));
    assertFalse(PhotosEditorQuality.supported(null, PhotosEditorQuality.PACKAGE, PhotosEditorQuality.VERSION));
  }

  @Test public void decoderSignatureOrContextFieldDriftIsRejectedBeforeAnyHookInstalls() throws Exception {
    PhotosEditorQuality.Bindings bindings = PhotosEditorQuality.Bindings.verify(Decoder.class, Model.class, Continuation.class);
    assertEquals(Uri.class, bindings.modelUri.getReturnType());
    assertEquals(Object.class, bindings.load.getReturnType());
    assertEquals(Context.class, bindings.context.getType());
    assertThrows(ReflectiveOperationException.class,
        () -> PhotosEditorQuality.Bindings.verify(WrongReturn.class, Model.class, Continuation.class));
    assertThrows(ReflectiveOperationException.class,
        () -> PhotosEditorQuality.Bindings.verify(WrongContext.class, Model.class, Continuation.class));
    assertThrows(ReflectiveOperationException.class,
        () -> PhotosEditorQuality.Bindings.verify(MissingBoolean.class, Model.class, Continuation.class));
    assertThrows(ReflectiveOperationException.class,
        () -> PhotosEditorQuality.Bindings.verify(Decoder.class, WrongModel.class, Continuation.class));
  }

  private static boolean eligible(String path, String owner, String mime, long width, long height,
      long pending, long trashed) {
    return PhotosEditorQuality.eligible(path, owner, mime, width, height, pending, trashed);
  }

  private static Uri wrapped(Uri original, String variant, String edits) {
    return new Uri.Builder().scheme("content").authority(PhotosEditorQuality.PACKAGE + ".contentprovider")
        .appendPath("-1").appendPath("1").appendPath(original.toString()).appendPath(variant)
        .appendPath(edits).appendPath("image/png").appendPath("12587349").build();
  }

  public static class Editor extends Activity {
    @Override public String getPackageName() { return PhotosEditorQuality.PACKAGE; }
  }
  interface Model { Uri b(); }
  interface WrongModel { String b(); }
  interface Continuation {}
  static final class Decoder {
    public final Context d = null;
    public final Object b(Model model, boolean fullSize, boolean timing, Continuation continuation) { return null; }
  }
  static final class WrongReturn {
    public final Context d = null;
    public final String b(Model model, boolean fullSize, boolean timing, Continuation continuation) { return null; }
  }
  static final class WrongContext {
    public final Object d = null;
    public final Object b(Model model, boolean fullSize, boolean timing, Continuation continuation) { return null; }
  }
  static final class MissingBoolean {
    public final Context d = null;
    public final Object b(Model model, boolean fullSize, Continuation continuation) { return null; }
  }

  public static final class FakeProvider extends ContentProvider {
    boolean enabled = true, denied, emptySetting;
    String owner = "com.android.systemui", omitColumn, nullColumn, lastMethod;
    int queries, rows = 1;
    long id = 8445;
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
      lastMethod = method;
      assertEquals(CombinedQsSettings.AOSP_SCREENSHOT_MENU, method);
      assertNull(arg); assertNull(extras);
      if (denied) throw new SecurityException("denied");
      if (emptySetting) return null;
      Bundle result = new Bundle();
      result.putBoolean(method, enabled);
      return result;
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
      if (denied) throw new SecurityException("denied");
      queries++;
      assertEquals(ORIGINAL, uri);
      assertNull(selection); assertNull(args); assertNull(order);
      java.util.ArrayList<String> columns = new java.util.ArrayList<>();
      for (String column : projection) {
        assertNotEquals("_data", column);
        if (!column.equals(omitColumn)) columns.add(column);
      }
      MatrixCursor cursor = new MatrixCursor(columns.toArray(new String[0]));
      for (int row = 0; row < rows; row++) {
        MatrixCursor.RowBuilder values = cursor.newRow();
        for (String column : columns) {
          Object value = switch (column) {
            case "_id" -> id;
            case "relative_path" -> "Pictures/Screenshots/";
            case "owner_package_name" -> owner;
            case "mime_type" -> "image/png";
            case "width" -> 1272;
            case "height" -> 2772;
            case "is_pending", "is_trashed" -> 0;
            default -> throw new AssertionError(column);
          };
          values.add(column.equals(nullColumn) ? null : value);
        }
      }
      return cursor;
    }
    @Override public String getType(Uri uri) { return "image/png"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new AssertionError("No media writes"); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new AssertionError("No media writes"); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new AssertionError("No media writes"); }
  }
}
