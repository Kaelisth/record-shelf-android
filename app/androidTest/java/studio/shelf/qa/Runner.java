package studio.shelf.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import java.lang.reflect.*;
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
      launch();
      String mode = args.getString("mode", "auto");
      if ("native".equals(mode) || ("auto".equals(mode) && web == null)) {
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
