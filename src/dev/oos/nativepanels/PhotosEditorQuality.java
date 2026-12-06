package dev.oos.nativepanels;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Version-bound Photos preview fix. Full-size saves and other media keep Photos' own policy. */
final class PhotosEditorQuality {
  static final String PACKAGE = "com.google.android.apps.photos";
  static final String VERSION = "8.2.1.1030128190";
  static final String EDITOR = PACKAGE + ".photoeditor.enchilada.fragments.PhotoEditorNextActivity";
  static final long PREVIEW_AREA = 1_500_000;
  static final long MAX_AREA = 6_000_000;
  private static final String[] COLUMNS = {
      MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH,
      MediaStore.MediaColumns.OWNER_PACKAGE_NAME, MediaStore.MediaColumns.MIME_TYPE,
      MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT,
      MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.IS_TRASHED
  };
  private final Bindings bindings;
  private final Map<Object, Session> pending = new WeakHashMap<>();
  private final AtomicInteger logBudget = new AtomicInteger(12);
  private static final AtomicInteger settingsLogBudget = new AtomicInteger(3);
  private volatile Session current;
  private Application observed;

  PhotosEditorQuality(Bindings bindings) { this.bindings = bindings; }

  static void install(ModuleEntry module, ClassLoader loader) throws ReflectiveOperationException {
    // These are the real DEX names, not JADX's synthetic "defpackage" package.
    Class<?> editor = loader.loadClass(EDITOR);
    if (!Activity.class.isAssignableFrom(editor) || !Modifier.isFinal(editor.getModifiers()))
      throw new NoSuchMethodException("Photos editor profile changed");
    Method create = editor.getDeclaredMethod("onCreate", Bundle.class);
    if (create.getReturnType() != void.class || !Modifier.isFinal(create.getModifiers()))
      throw new NoSuchMethodException("Photos editor lifecycle changed");
    create.setAccessible(true);
    Bindings bindings = Bindings.verify(loader.loadClass("auty"), loader.loadClass("anod"),
        loader.loadClass("cuzp"));
    PhotosEditorQuality quality = new PhotosEditorQuality(bindings);
    module.hook(bindings.load).setId("native-panels:photos-screenshot-preview")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          Object receiver = chain.getThisObject();
          Object[] arguments = null;
          Session selected = null;
          try {
            Object model = chain.getArg(0);
            Context context = (Context) bindings.context.get(receiver);
            Uri media = model == null ? null : (Uri) bindings.modelUri.invoke(model);
            selected = quality.select(context, media, Boolean.TRUE.equals(chain.getArg(1)));
            synchronized (quality.pending) {
              // A different request on this loader cannot inherit a previous request's diagnostic.
              if (model != null) quality.pending.remove(receiver);
              if (selected != null) quality.pending.put(receiver, selected);
            }
            if (selected != null) {
              arguments = chain.getArgs().toArray();
              arguments[1] = true; // EPv2InitDataLoader's loadFullSize; never its save/output path.
              quality.note("fullSize=true source=" + selected.media.width + "x" + selected.media.height);
            }
          } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Schema, permission, settings and media failures leave the original invocation intact.
          }
          Object result = arguments == null ? chain.proceed() : chain.proceed(arguments);
          // A suspend function can return its Bitmap on a later invocation with a null model.
          try {
            if (result instanceof Bitmap bitmap) {
              Session request;
              synchronized (quality.pending) { request = quality.pending.remove(receiver); }
              if (request != null && quality.active(request))
                quality.note("bitmap=" + bitmap.getWidth() + "x" + bitmap.getHeight()
                    + " expected=" + request.media.width + "x" + request.media.height);
            }
          } catch (RuntimeException | LinkageError unavailable) { }
          return result;
        });
    module.hook(create).setId("native-panels:photos-editor-session")
        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
          Activity activity = (Activity) chain.getThisObject();
          quality.begin(activity);
          try { return chain.proceed(); }
          catch (Throwable failure) { quality.end(activity); throw failure; }
        });
    quality.note("hook=ready");
  }

  void begin(Activity activity) {
    end(null);
    try {
      if (!profile(activity)) { note("session=unsupported-profile"); return; }
      if (!enabled(activity)) { note("session=disabled-or-unavailable"); return; }
      Media media = readMedia(activity, activity.getIntent() == null ? null : activity.getIntent().getData());
      if (media == null) { note("session=unverified-media"); return; }
      Application app = activity.getApplication();
      if (observed == null) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
          @Override public void onActivityCreated(Activity a, Bundle state) {}
          @Override public void onActivityStarted(Activity a) {
            // Initial decoding may run before onResume; returning to a stopped editor is revalidated.
            if (EDITOR.equals(a.getClass().getName()) && current == null) begin(a);
          }
          @Override public void onActivityResumed(Activity a) {}
          @Override public void onActivityPaused(Activity a) {}
          @Override public void onActivityStopped(Activity a) { end(a); }
          @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
          @Override public void onActivityDestroyed(Activity a) { end(a); }
        });
        observed = app;
      }
      current = new Session(activity, media);
      note("session=verified");
    } catch (RuntimeException | LinkageError unavailable) { end(null); }
  }

  void end(Activity activity) {
    Session previous = current;
    if (activity != null && (previous == null || previous.activity.get() != activity)) return;
    current = null;
    synchronized (pending) { pending.clear(); }
  }

  Session select(Context context, Uri modelUri, boolean alreadyFullSize) {
    Session session = current;
    if (alreadyFullSize || !active(session) || !profile(context) || !enabled(context)) return null;
    Uri original = originalMediaUri(modelUri);
    if (original == null || !session.media.uri.equals(original)) {
      note("request=model-mismatch");
      return null;
    }
    Activity activity = session.activity.get();
    Uri intentUri = activity == null || activity.getIntent() == null ? null
        : originalMediaUri(activity.getIntent().getData());
    if (!original.equals(intentUri)) return null;
    // Check the row again at the point of use; an intent, URI or cached width is not authority.
    Media fresh = readMedia(context, original);
    return fresh != null && fresh.width == session.media.width && fresh.height == session.media.height
        ? session : null;
  }

  private boolean active(Session session) {
    if (session == null || current != session) return false;
    Activity activity = session.activity.get();
    return activity != null && !activity.isFinishing() && !activity.isDestroyed();
  }

  private void note(String message) {
    if (logBudget.getAndDecrement() > 0) Log.i("OOSNativePanels", "photos-preview " + message);
  }

  static boolean supported(String model, String packageName, String version) {
    return "PLK110".equals(model) && PACKAGE.equals(packageName) && VERSION.equals(version);
  }

  private static boolean profile(Context context) {
    if (context == null) return false;
    try {
      PackageInfo info = context.getPackageManager().getPackageInfo(PACKAGE, 0);
      return supported(Build.MODEL, context.getPackageName(), info.versionName);
    } catch (Exception | LinkageError unavailable) { return false; }
  }

  static boolean enabled(Context context) {
    if (context == null) return false;
    try {
      Bundle result = context.getContentResolver().call(CombinedQsSettings.SCREENSHOT_URI,
          CombinedQsSettings.AOSP_SCREENSHOT_MENU, null, null);
      if (result == null) settingNote("empty response");
      else if (!result.getBoolean(CombinedQsSettings.AOSP_SCREENSHOT_MENU, false)) settingNote("switch off");
      return result != null && result.getBoolean(CombinedQsSettings.AOSP_SCREENSHOT_MENU, false);
    } catch (RuntimeException | LinkageError unavailable) {
      settingNote(unavailable.getClass().getSimpleName() + ": " + unavailable.getMessage());
      return false;
    }
  }

  private static void settingNote(String reason) {
    if (settingsLogBudget.getAndDecrement() > 0)
      Log.i("OOSNativePanels", "photos-preview settings=" + reason);
  }

  /** Accept only the observed ORIGINAL/NONE wrapper, or a single external MediaStore image row. */
  static Uri originalMediaUri(Uri input) {
    if (input == null || !"content".equals(input.getScheme())
        || input.getQuery() != null || input.getFragment() != null) return null;
    Uri media = input;
    if ((PACKAGE + ".contentprovider").equals(input.getAuthority())) {
      List<String> parts = input.getPathSegments();
      if (parts.size() != 7 || !"-1".equals(parts.get(0)) || !"1".equals(parts.get(1))
          || !"ORIGINAL".equals(parts.get(3)) || !"NONE".equals(parts.get(4))
          || !"image/png".equals(parts.get(5))) return null;
      media = Uri.parse(parts.get(2));
    }
    if (!"content".equals(media.getScheme()) || !"media".equals(media.getAuthority())
        || media.getQuery() != null || media.getFragment() != null) return null;
    List<String> parts = media.getPathSegments();
    if (parts.size() != 4 || !("external".equals(parts.get(0)) || "external_primary".equals(parts.get(0)))
        || !"images".equals(parts.get(1)) || !"media".equals(parts.get(2))) return null;
    try {
      long id = Long.parseLong(parts.get(3));
      if (id <= 0 || !Long.toString(id).equals(parts.get(3))) return null;
    } catch (NumberFormatException invalid) { return null; }
    return media;
  }

  static boolean eligible(String path, String owner, String mime, long width, long height,
      long pending, long trashed) {
    if (!"Pictures/Screenshots/".equals(path) || !"com.android.systemui".equals(owner)
        || !"image/png".equals(mime) || pending != 0 || trashed != 0
        || width <= 0 || height <= 0 || width > MAX_AREA || height > MAX_AREA) return false;
    long area = width * height;
    return area > PREVIEW_AREA && area <= MAX_AREA;
  }

  static Media readMedia(Context context, Uri input) {
    Uri uri = originalMediaUri(input);
    if (context == null || uri == null) return null;
    try (Cursor cursor = context.getContentResolver().query(uri, COLUMNS, null, null, null)) {
      if (cursor == null || cursor.getCount() != 1 || !cursor.moveToFirst()) return null;
      for (String column : COLUMNS)
        if (cursor.isNull(cursor.getColumnIndexOrThrow(column))) return null;
      long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID));
      String path = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH));
      String owner = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.OWNER_PACKAGE_NAME));
      String mime = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE));
      long width = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH));
      long height = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT));
      long pending = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING));
      long trashed = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_TRASHED));
      if (!Long.toString(id).equals(uri.getLastPathSegment())
          || !eligible(path, owner, mime, width, height, pending, trashed)) return null;
      return new Media(uri, (int) width, (int) height);
    } catch (RuntimeException | LinkageError unavailable) { return null; }
  }

  static final class Media {
    final Uri uri;
    final int width, height;
    Media(Uri uri, int width, int height) { this.uri = uri; this.width = width; this.height = height; }
  }

  static final class Session {
    final WeakReference<Activity> activity;
    final Media media;
    Session(Activity activity, Media media) { this.activity = new WeakReference<>(activity); this.media = media; }
  }

  static final class Bindings {
    final Method load, modelUri;
    final Field context;
    private Bindings(Method load, Method modelUri, Field context) {
      this.load = load; this.modelUri = modelUri; this.context = context;
    }
    static Bindings verify(Class<?> loader, Class<?> model, Class<?> continuation)
        throws ReflectiveOperationException {
      if (!Modifier.isFinal(loader.getModifiers()) || !model.isInterface() || !continuation.isInterface())
        throw new NoSuchMethodException("Photos loader profile changed");
      Method load = loader.getDeclaredMethod("b", model, boolean.class, boolean.class, continuation);
      Method uri = model.getDeclaredMethod("b");
      Field context = loader.getDeclaredField("d");
      if (load.getReturnType() != Object.class || !Modifier.isPublic(load.getModifiers())
          || !Modifier.isFinal(load.getModifiers()) || Modifier.isStatic(load.getModifiers())
          || uri.getReturnType() != Uri.class || !Modifier.isPublic(uri.getModifiers())
          || !Modifier.isAbstract(uri.getModifiers()) || context.getType() != Context.class
          || !Modifier.isPublic(context.getModifiers()) || !Modifier.isFinal(context.getModifiers())
          || Modifier.isStatic(context.getModifiers()))
        throw new NoSuchMethodException("Photos decoder signature changed");
      load.setAccessible(true); uri.setAccessible(true); context.setAccessible(true);
      return new Bindings(load, uri, context);
    }
  }
}
