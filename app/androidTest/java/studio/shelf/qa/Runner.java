package studio.shelf.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.WebView;
import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public final class Runner extends Instrumentation {
  private static final String BASE = "content://studio.shelf.qa.samples/";
  private Bundle args;
  private Activity activity;
  private WebView web;
  private final AtomicReference<Throwable> uiError = new AtomicReference<>();

  @Override
  public void onCreate(Bundle arguments) {
    super.onCreate(arguments);
    args = arguments == null ? new Bundle() : arguments;
    start();
  }

  private void record(String s) {
    android.util.Log.i("ShelfSmoke", s);
  }

  private WebView find(View v) {
    if (v instanceof WebView) return (WebView) v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        WebView w = find(g.getChildAt(i));
        if (w != null) return w;
      }
    }
    return null;
  }

  private void launch() {
    Intent i =
        new Intent()
            .setClassName("studio.shelf.player", "studio.shelf.player.PlayerActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    activity = startActivitySync(i);
    runOnMainSync(() -> web = find(activity.getWindow().getDecorView()));
  }

  private String js(String expr) throws Exception {
    CountDownLatch ready = new CountDownLatch(1);
    AtomicReference<String> out = new AtomicReference<>("");
    runOnMainSync(
        () ->
            web.evaluateJavascript(
                expr,
                value -> {
                  out.set(value);
                  ready.countDown();
                }));
    if (!ready.await(180, TimeUnit.SECONDS))
      throw new AssertionError("WebView did not return " + expr);
    return out.get();
  }

  private void waitFor(String label, String expr, int seconds) throws Exception {
    long end = SystemClock.elapsedRealtime() + Math.max(60, seconds) * 1000L;
    String value = "";
    do {
      value = js(expr);
      if ("true".equals(value)) {
        record("PASS " + label);
        return;
      }
      SystemClock.sleep(500);
    } while (SystemClock.elapsedRealtime() < end);
    throw new AssertionError(
        label
            + " evaluated as "
            + value
            + "; body: "
            + js("document.body && document.body.innerText.slice(0,320)"));
  }

  private void picked(int request, String name, String lyricId) throws Exception {
    final Method result =
        activity
            .getClass()
            .getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
    result.setAccessible(true);
    final Field field = activity.getClass().getDeclaredField("lyricsFor");
    field.setAccessible(true);
    uiError.set(null);
    runOnMainSync(
        () -> {
          try {
            if (lyricId != null) field.set(activity, lyricId);
            result.invoke(
                activity,
                request,
                Activity.RESULT_OK,
                new Intent().setData(Uri.parse(BASE + name)));
          } catch (Throwable t) {
            uiError.set(t);
          }
        });
    if (uiError.get() != null) throw new AssertionError(uiError.get());
  }

  private void grantFixture() throws Exception {
    Uri uri = Uri.parse(BASE + "cover.mp3");
    java.lang.Exception issue = null;
    for (int attempt = 0; attempt < 4; attempt++) {
      try (java.io.InputStream sample =
          getTargetContext().getContentResolver().openInputStream(uri)) {
        if (sample != null && sample.read() != -1) {
          record("PASS actual provider sample read");
          return;
        }
      } catch (java.lang.Exception e) {
        issue = e;
      }
      if (attempt == 0)
        runOnMainSync(
            () ->
                activity.startActivity(
                    new Intent().setClassName("studio.shelf.qa", "studio.shelf.qa.GrantFixture")));
      SystemClock.sleep(750);
    }
    throw new AssertionError("fixture provider stream", issue);
  }

  private Object invoke(Object object, String name, Class<?>[] signature, Object... args)
      throws Exception {
    Method m = object.getClass().getDeclaredMethod(name, signature);
    m.setAccessible(true);
    try {
      return m.invoke(object, args);
    } catch (InvocationTargetException e) {
      throw new AssertionError(e.getCause());
    }
  }

  private Object get(Object object, String name) throws Exception {
    return invoke(object, name, new Class<?>[0]);
  }

  private void uiCall(Object object, String method, Class<?>[] signature, Object... args)
      throws Exception {
    uiError.set(null);
    runOnMainSync(
        () -> {
          try {
            invoke(object, method, signature, args);
          } catch (Throwable t) {
            uiError.set(t);
          }
        });
    if (uiError.get() != null) throw new AssertionError(uiError.get());
  }

  private interface Check {
    boolean passes() throws Exception;
  }

  private void await(String label, Check check) throws Exception {
    long until = SystemClock.elapsedRealtime() + 90000;
    do {
      if (check.passes()) {
        record("PASS " + label);
        return;
      }
      SystemClock.sleep(300);
    } while (SystemClock.elapsedRealtime() < until);
    throw new AssertionError(label);
  }

  private org.json.JSONObject status(Object p) throws Exception {
    return new org.json.JSONObject((String) get(p, "status"));
  }

  @android.annotation.TargetApi(30)
  private void cutoutSmoke(View surface) throws Exception {
    ViewGroup root = (ViewGroup) surface.getParent();
    View window = activity.getWindow().getDecorView();
    WindowInsets original = root.getRootWindowInsets();
    int w = window.getWidth(), h = window.getHeight(), left = w / 6, top = h / 10;
    DisplayCutout cutout = new DisplayCutout(Insets.of(left, top, 0, 0),
        new Rect(0, h / 3, left, 2 * h / 3), new Rect(w / 3, 0, 2 * w / 3, top), null, null);
    WindowInsets simulated = new WindowInsets.Builder(original).setDisplayCutout(cutout).build();
    boolean wasExpanded = (boolean) getField(surface, "expanded");
    try {
      uiCall(surface, "showPlayer", new Class<?>[0]);
      CountDownLatch frames = new CountDownLatch(1);
      runOnMainSync(() -> {
        root.dispatchApplyWindowInsets(simulated);
        // The native player posts its control layout when its safe viewport changes size.
        root.postOnAnimation(() -> root.postOnAnimation(frames::countDown));
      });
      if (!frames.await(15, TimeUnit.SECONDS)) throw new AssertionError("No cutout layout frame");
      FutureTask<Void> check = new FutureTask<>(() -> {
        int[] origin = new int[2];
        surface.getLocationInWindow(origin);
        Rect full = new Rect(0, 0, w, h);
        if (origin[0] != 0 || origin[1] != 0 || surface.getWidth() != w || surface.getHeight() != h
            || surface.getBackground() == null || !full.equals(surface.getBackground().getBounds()))
          throw new AssertionError("Player backdrop does not cover the full window");
        Rect safe = new Rect(left, top, w, h);
        for (String label : new String[] {"返回音乐库", "随机播放", "播放队列"}) {
          ArrayList<View> matches = new ArrayList<>();
          surface.findViewsWithText(matches, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
          View control = null;
          for (View match : matches) if (match.isShown() && match.isClickable()) control = match;
          if (control == null) throw new AssertionError("Missing player control: " + label);
          control.getLocationInWindow(origin);
          Rect bounds = new Rect(origin[0], origin[1], origin[0] + control.getWidth(),
              origin[1] + control.getHeight());
          if (bounds.isEmpty() || !safe.contains(bounds))
            throw new AssertionError(label + " at " + bounds + " outside " + safe);
        }
        return null;
      });
      runOnMainSync(check);
      check.get();
      record("PASS native backdrop fills cutout bands and accessible controls stay inside");
    } finally {
      runOnMainSync(() -> root.dispatchApplyWindowInsets(original));
      if (!wasExpanded) uiCall(surface, "closePlayer", new Class<?>[0]);
    }
  }

  private void nativeSmoke() throws Exception {
    Object p = getField(activity, "player"), local = getField(activity, "local");
    Object ui = getField(activity, "nativeUI");
    record(
        "Activity="
            + activity.getClass().getName()
            + ", presentation="
            + (ui != null ? ui.getClass().getSimpleName() : "WebView"));
    if (ui != null) {
      View v = (View) ui;
      await(
          "native view attached",
          () -> v.isAttachedToWindow() && v.getWidth() > 0 && v.getHeight() > 0);
      if (android.os.Build.VERSION.SDK_INT >= 30) cutoutSmoke(v);
    }
    grantFixture();
    String id = "local-bfa9a7434ff1b1be822cc453";
    picked(31, "cover.mp3", null);
    Class<?>[] idParam = {String.class};
    await(
        "import callback stores tagged track",
        () -> invoke(local, "imported", idParam, id) != null);
    org.json.JSONObject track = (org.json.JSONObject) invoke(local, "imported", idParam, id);
    if (!"月轮测试".equals(track.optString("title"))
        || !"测试演奏者".equals(track.optString("artist"))
        || track.optDouble("duration") < 2) throw new AssertionError("ID3 read: " + track);
    String c = track.optString("cover");
    if (!c.startsWith("https://art.shelf.invalid/")) throw new AssertionError("art URL " + c);
    java.io.File dir = (java.io.File) getField(local, "artwork");
    java.io.File cover = new java.io.File(dir, android.net.Uri.parse(c).getLastPathSegment());
    android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(cover.getPath());
    if (bitmap == null || bitmap.getWidth() < 20) throw new AssertionError("embedded JPEG failed");
    record(
        "PASS embedded art "
            + bitmap.getWidth()
            + "x"
            + bitmap.getHeight()
            + ", duration="
            + track.optDouble("duration"));
    bitmap.recycle();
    picked(32, "words.lrc", id);
    await(
        "imported synchronized LRC",
        () -> {
          org.json.JSONObject snapshot = new org.json.JSONObject((String) get(local, "snapshot"));
          org.json.JSONArray rows = snapshot.getJSONObject("lyricsOverrides").optJSONArray(id);
          return rows != null
              && rows.length() > 0
              && rows.getJSONArray(0).getDouble(0) == 0
              && "独立时间轴".equals(rows.getJSONArray(0).getString(1));
        });
    org.json.JSONObject demo =
        new org.json.JSONObject()
            .put("id", "demo-moon")
            .put("title", "四季ノ唄")
            .put("artist", "MINMI")
            .put("cover", "art/moon.jpg")
            .put("uri", "asset:///audio/night.m4a");
    org.json.JSONArray ordered = new org.json.JSONArray().put(track).put(demo);
    uiCall(
        p,
        "queue",
        new Class<?>[] {String.class, String.class, boolean.class},
        ordered.toString(),
        "1",
        false);
    uiCall(
        p,
        "select",
        new Class<?>[] {org.json.JSONObject.class, double.class, boolean.class},
        track,
        0d,
        true);
    await(
        "native imported audio playing",
        () -> {
          org.json.JSONObject s = status(p);
          return id.equals(s.optString("trackId"))
              && s.optBoolean("playing")
              && s.optDouble("position") > 0;
        });
    android.media.session.MediaSession session =
        (android.media.session.MediaSession) getField(p, "session");
    android.media.session.MediaController controller =
        new android.media.session.MediaController(getTargetContext(), session.getSessionToken());
    android.media.session.MediaController.TransportControls controls =
        controller.getTransportControls();
    controls.pause();
    await("system MediaSession pause", () -> !status(p).optBoolean("playing"));
    controls.seekTo(1800);
    await("system MediaSession seek", () -> Math.abs(status(p).optDouble("position") - 1.8) < .35);
    controls.skipToNext();
    await(
        "MediaSession advances into bundled audio",
        () -> {
          org.json.JSONObject s = status(p);
          return s.optBoolean("playing") && "demo-moon".equals(s.optString("trackId"));
        });
    if (getField(p, "service") == null) throw new AssertionError("foreground service unavailable");
    record("PASS media playback service active");
    runOnMainSync(() -> activity.finish());
    controls.pause();
    await("system pause after Activity closes", () -> !status(p).optBoolean("playing"));
    controls.play();
    await("background media resumes with Activity closed", () -> status(p).optBoolean("playing"));
    controls.pause();
  }

  private void smoke() throws Exception {
    waitFor(
        "front end initialized",
        "Boolean(window.App && window.AndroidHost && App.albums.length >= 1)",
        70);
    record("WebView " + js("navigator.userAgent"));
    record(
        "base "
            + js(
                "({track:App.state.trackId, albums:App.albums.length,tracks:App.tracks.length,"
                    + " rendered:document.querySelector('#library').innerText.slice(0,110),"
                    + " status:JSON.parse(AndroidHost.status())})"));
    js("App.openPlayer();true");
    waitFor("full player opens", "document.getElementById('player').hidden===false", 10);
    js("App.back();true");
    waitFor("back restores library", "document.getElementById('library').hidden===false", 10);
    grantFixture();
    picked(31, "cover.mp3", null);
    String fixture =
        "App.tracks.find(function(t){return t.id==='local-bfa9a7434ff1b1be822cc453';})";
    waitFor("native tagged import appears in library", "Boolean(" + fixture + ")", 35);
    js("window.qTrack=" + fixture + ";true");
    record(
        "metadata "
            + js(
                "({id:qTrack.id,title:qTrack.title,artist:qTrack.artist,cover:qTrack.cover,duration:qTrack.duration})"));
    waitFor(
        "metadata and duration",
        "qTrack.artist==='测试演奏者' && qTrack.duration>2 &&"
            + " qTrack.cover.startsWith('https://art.shelf.invalid/')",
        8);
    js("window.qCover=new Image();qCover.src=qTrack.cover;true");
    waitFor(
        "embedded artwork decodes through offline WebView handler",
        "qCover.complete && qCover.naturalWidth>0",
        20);
    js("App.play(qTrack.id);true");
    waitFor(
        "real MediaPlayer active",
        "(function(s){return s.trackId===qTrack.id && s.playing && App.state.playing &&"
            + " s.position>0;})(JSON.parse(AndroidHost.status()))",
        30);
    js("App.toggle();true");
    waitFor("pause", "!JSON.parse(AndroidHost.status()).playing", 10);
    js("App.seek(2);true");
    waitFor("seek while paused", "Math.abs(JSON.parse(AndroidHost.status()).position-2)<.60", 10);
    String quoted = js("qTrack.id");
    String id = quoted.substring(1, quoted.length() - 1);
    picked(32, "words.lrc", id);
    waitFor(
        "LRC import with timestamp",
        "(function(t){return"
            + " t&&t.lyrics&&t.lyrics[0]&&t.lyrics[0][0]===0&&t.lyrics[0][1]==='独立时间轴';})(App.tracks.find(function(t){return"
            + " t.id===qTrack.id;}))",
        30);
    js("App.openPlayer();true");
    waitFor(
        "imported lyrics visible",
        "document.getElementById('player').innerText.indexOf('独立时间轴')>=0",
        15);
    js("App.closePlayer();App.play('demo-moon');true");
    waitFor(
        "bundled playback starts",
        "(function(s){return"
            + " s.trackId==='demo-moon'&&s.playing;})(JSON.parse(AndroidHost.status()))",
        25);
    Object p = getField(activity, "player");
    Method status = p.getClass().getDeclaredMethod("status");
    status.setAccessible(true);
    android.media.session.MediaSession session =
        (android.media.session.MediaSession) getField(p, "session");
    android.media.session.MediaController c =
        new android.media.session.MediaController(getTargetContext(), session.getSessionToken());
    c.getTransportControls().skipToNext();
    waitFor(
        "MediaSession next updates native and UI",
        "(function(s){return s.trackId!=='demo-moon' && s.playing &&"
            + " s.trackId===App.state.trackId;})(JSON.parse(AndroidHost.status()))",
        20);
    runOnMainSync(() -> activity.finish());
    SystemClock.sleep(1000);
    c.getTransportControls().pause();
    boolean paused = false;
    for (int i = 0; i < 24; i++) {
      if (!new org.json.JSONObject((String) status.invoke(p)).optBoolean("playing")) {
        paused = true;
        break;
      }
      SystemClock.sleep(250);
    }
    if (!paused) throw new AssertionError("pause after Activity closure");
    c.getTransportControls().play();
    boolean background = false;
    for (int i = 0; i < 32; i++) {
      if (new org.json.JSONObject((String) status.invoke(p)).optBoolean("playing")) {
        background = true;
        break;
      }
      SystemClock.sleep(250);
    }
    if (!background) throw new AssertionError("media did not resume with no Activity");
    record("PASS MediaSession pause and resume with Activity closed");
    c.getTransportControls().pause();
  }

  private static Object getField(Object obj, String n) throws Exception {
    Field f = obj.getClass().getDeclaredField(n);
    f.setAccessible(true);
    return f.get(obj);
  }

  // Run against a disposable app install. This mode seeds a pre-statistics cached import.
  private static final String LEGACY_ID = "local-010101010101010101010101";
  private static final long LEGACY_TIME = 1577836800000L;

  private void seedLegacyImport() throws Exception {
    android.content.SharedPreferences store =
        getTargetContext().getSharedPreferences("local_library_v1", 0);
    if (!store.getAll().isEmpty())
      throw new AssertionError("Mode library requires fresh target app data");
    java.io.File dir = new java.io.File(getTargetContext().getFilesDir(), "imports");
    if (!dir.isDirectory() && !dir.mkdirs()) throw new AssertionError("fixture directory");
    java.io.File file = new java.io.File(dir, LEGACY_ID);
    try (java.io.InputStream in = getTargetContext().getAssets().open("audio/night.m4a");
        java.io.OutputStream out = new java.io.FileOutputStream(file)) {
      byte[] buffer = new byte[8192];
      int count;
      while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
    }
    if (!file.setLastModified(LEGACY_TIME)) throw new AssertionError("fixture timestamp");
    org.json.JSONObject row = new org.json.JSONObject()
        .put("id", LEGACY_ID).put("uri", Uri.fromFile(file).toString())
        .put("albumId", "legacy-album").put("album", "Legacy album")
        .put("title", "Legacy recording").put("artist", "Fixture")
        .put("duration", 48).put("demo", false);
    if (!store.edit().putString("tracks", new org.json.JSONObject().put(LEGACY_ID, row).toString())
        .commit()) throw new AssertionError("could not seed upgrade fixture");
  }

  private org.json.JSONObject catalogItem(Object library, String group, String id) throws Exception {
    org.json.JSONArray items = new org.json.JSONObject((String) get(library, "snapshot")).getJSONArray(group);
    for (int i = 0; i < items.length(); i++)
      if (id.equals(items.getJSONObject(i).getString("id"))) return items.getJSONObject(i);
    throw new AssertionError("Missing " + group + " item " + id);
  }

  private void librarySmoke() throws Exception {
    Object local = getField(activity, "local");
    Object transport = getField(activity, "player");
    org.json.JSONObject legacy = catalogItem(local, "tracks", LEGACY_ID);
    if (legacy.getLong("addedAt") != LEGACY_TIME || legacy.getLong("playCount") != 0)
      throw new AssertionError("Migration lost cached file date or initial count: " + legacy);
    grantFixture();
    String imported = "local-bfa9a7434ff1b1be822cc453";
    long beforeImport = System.currentTimeMillis();
    picked(31, "cover.mp3", null);
    await("new tagged import", () -> invoke(local,"imported",new Class<?>[]{String.class},imported) != null);
    org.json.JSONObject fresh = catalogItem(local, "tracks", imported);
    long addedAt = fresh.getLong("addedAt");
    if (addedAt < beforeImport || addedAt > System.currentTimeMillis())
      throw new AssertionError("unexpected first import timestamp: " + addedAt);
    if ((boolean) invoke(local, "add", new Class<?>[]{Uri.class},Uri.parse(BASE + "cover.mp3"))
        || catalogItem(local,"tracks",imported).getLong("addedAt") != addedAt)
      throw new AssertionError("duplicate import changed its timestamp");

    Class<?>[] select = {org.json.JSONObject.class, double.class, boolean.class};
    uiCall(transport, "select", select, legacy, 0d, false);
    await("preparation without increment", () -> !status(transport).optBoolean("loading")
        && LEGACY_ID.equals(status(transport).optString("trackId")));
    if (catalogItem(local, "tracks", LEGACY_ID).getLong("playCount") != 0)
      throw new AssertionError("preparation incremented play count");
    uiCall(transport,"setPlaying",new Class<?>[]{boolean.class},true);
    await("first real MediaPlayer start", () -> status(transport).getBoolean("playing")
        && catalogItem(local, "tracks", LEGACY_ID).getLong("playCount") == 1);
    uiCall(transport,"setPlaying",new Class<?>[]{boolean.class},false);
    uiCall(transport,"seek",new Class<?>[]{double.class},2d);
    uiCall(transport,"setPlaying",new Class<?>[]{boolean.class},true);
    await("resumed import", () -> status(transport).getBoolean("playing"));
    if (catalogItem(local, "tracks", LEGACY_ID).getLong("playCount") != 1)
      throw new AssertionError("seek/resume incremented play count");
    uiCall(transport,"select",select,legacy,3d,true);
    await("new selection increments album and track", () ->
        catalogItem(local, "tracks", LEGACY_ID).getLong("playCount") == 2
        && catalogItem(local, "albums", "legacy-album").getLong("playCount") == 2
        && status(transport).getBoolean("playing"));
    Object decoder = getField(transport, "mp");
    uiCall(activity,"removeSamples",new Class<?>[0]);
    org.json.JSONObject snapshot = new org.json.JSONObject((String) get(local, "snapshot"));
    if (!snapshot.getBoolean("samplesRemoved") || snapshot.getJSONArray("tracks").length() != 2
        || snapshot.getJSONArray("albums").length() != 2)
      throw new AssertionError("demo removal disturbed imported catalog");
    org.json.JSONObject state = status(transport);
    if (!state.getBoolean("playing") || !LEGACY_ID.equals(state.getString("trackId"))
        || decoder != getField(transport, "mp") || state.getDouble("position") < 2.7)
      throw new AssertionError("clearing demo entries interrupted imported playback: " + state);
    if (catalogItem(local, "tracks", imported).getLong("addedAt") != addedAt
        || catalogItem(local, "tracks", LEGACY_ID).getLong("playCount") != 2
        || (boolean) get(local,"removeSamples"))
      throw new AssertionError("second removal or stored statistics");
    uiCall(transport,"setPlaying",new Class<?>[]{boolean.class},false);
    record("PASS cached legacy dates, new and duplicate import, real play counts, surviving playback");
  }

  @Override
  public void onStart() {
    Bundle test = new Bundle();
    test.putString("class", getClass().getName());
    test.putString("test", "playerSmoke");
    test.putInt("current", 1);
    test.putInt("numtests", 1);
    sendStatus(1, new Bundle(test));
    Bundle result = new Bundle();
    try {
      String mode = args.getString("mode", "auto");
      if ("library".equals(mode)) seedLegacyImport();
      launch();
      if ("library".equals(mode)) {
        librarySmoke();
      } else if ("native".equals(mode) || ("auto".equals(mode) && web == null)) {
        nativeSmoke();
      } else if (web != null && ("auto".equals(mode) || "web".equals(mode))) {
        smoke();
      } else
        throw new AssertionError(
            "Unsupported instrumentation mode or unavailable WebView: " + mode);
      test.putString("stream", "Player smoke passed.\n");
      sendStatus(0, test);
      result.putString("stream", "All requested checks passed.\n");
    } catch (Throwable t) {
      String trace = android.util.Log.getStackTraceString(t);
      test.putString("stack", trace);
      test.putString("stream", "FAILED " + trace);
      sendStatus(-2, test);
      result.putString("stream", "FAILED " + trace);
    }
    finish(Activity.RESULT_OK, result);
  }
}
