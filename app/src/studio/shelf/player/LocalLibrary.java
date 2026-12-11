package studio.shelf.player;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LocalLibrary {
    private static final String[] COLORS = {
            "#d4c0b2", "#91a7b9", "#c3c6a0", "#c599a0", "#c6b591",
            "#a8bbc0", "#b1abbe", "#c0a18f", "#a4ac9b"
    };
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,4}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern OFFSET = Pattern.compile("(?i)\\[offset\\s*:\\s*([+-]?\\d+)\\s*\\]");
    private static LocalLibrary instance;
    static synchronized LocalLibrary get(Context ctx) {
        if (instance == null) instance = new LocalLibrary(ctx.getApplicationContext());
        return instance;
    }

    static final String COVER_HOST = "art.shelf.invalid";
    static final String COVER_BASE = "https://" + COVER_HOST + "/";
    static final String COVER_NAME = "album-[0-9a-f]{24}\\.jpg";
    private static final String LEGACY_COVER_BASE = "file:///android_asset/localart/";

    private final Context ctx;
    private final SharedPreferences store;
    private final JSONObject tracks;
    private JSONObject overrides;
    private JSONObject playCounts;
    private final JSONObject samples = new JSONObject();
    private final JSONArray sampleAlbums;
    private final long installedAt;
    private final Object importLock = new Object();
    private boolean samplesRemoved;
    private long lastAddedAt;
    final File artwork;

    private LocalLibrary(Context context) {
        ctx = context;
        store = ctx.getSharedPreferences("local_library_v1", Context.MODE_PRIVATE);
        tracks = readMap("tracks");
        overrides = readMap("overrides");
        playCounts = readMap("playCounts");
        samplesRemoved = store.getBoolean("samplesRemoved", false);
        long firstInstall;
        try { firstInstall = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).firstInstallTime; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
        installedAt = firstInstall;
        try (InputStream in = ctx.getAssets().open("catalog.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
            JSONObject bundled = new JSONObject(bytes.toString("UTF-8"));
            sampleAlbums = bundled.getJSONArray("albums");
            JSONArray songs = bundled.getJSONArray("tracks");
            for (int i = 0; i < songs.length(); i++) {
                JSONObject t = songs.getJSONObject(i);
                samples.put(t.getString("id"), t);
            }
        } catch (IOException | JSONException e) { throw new IllegalStateException("Cannot read music catalog", e); }
        artwork = new File(ctx.getFilesDir(), "covers");
        artwork.mkdirs();
        boolean changed=false;
        // v1.0 stored tracks in insertion order. Prefer each permission/copy's actual time.
        long migrationBase = System.currentTimeMillis() - tracks.length();
        java.util.Map<String, Long> grantTimes = new java.util.HashMap<>();
        for (UriPermission grant : ctx.getContentResolver().getPersistedUriPermissions()) {
            grantTimes.put(grant.getUri().toString(), grant.getPersistedTime());
        }
        for (Iterator<String> keys=tracks.keys(); keys.hasNext();) {
            JSONObject track=tracks.optJSONObject(keys.next());
            if (track==null) continue;
            if (track.optLong("addedAt") <= 0) {
                String source = track.optString("uri");
                Uri uri = Uri.parse(source);
                Long grantTime = grantTimes.get(source);
                long known = grantTime == null ? 0 : grantTime;
                if (known <= 0 && "file".equals(uri.getScheme()) && uri.getPath() != null)
                    known = new File(uri.getPath()).lastModified();
                try { track.put("addedAt", known > 0 ? known : ++migrationBase); }
                catch (JSONException e) { throw new IllegalStateException(e); }
                changed = true;
            }
            lastAddedAt = Math.max(lastAddedAt, track.optLong("addedAt"));
            String old=track.optString("cover");
            if (old.startsWith(LEGACY_COVER_BASE)) {
                String filename=old.substring(LEGACY_COVER_BASE.length());
                try {track.put("cover",filename.matches(COVER_NAME) ? COVER_BASE+filename : "");}
                catch (JSONException ignored) {}
                changed=true;
            }
        }
        if(changed) store.edit().putString("tracks",tracks.toString()).apply();
    }

    private JSONObject readMap(String key) {
        try { return new JSONObject(store.getString(key, "{}")); }
        catch (JSONException malformed) { return new JSONObject(); }
    }

    synchronized String snapshot() {
        JSONArray allTracks = new JSONArray();
        LinkedHashMap<String, JSONObject> albums = new LinkedHashMap<>();
        try {
            if (!samplesRemoved) {
                for (int i = 0; i < sampleAlbums.length(); i++) {
                    JSONObject album = new JSONObject(sampleAlbums.getJSONObject(i).toString());
                    JSONArray ids = album.getJSONArray("tracks");
                    album.put("tracks", new JSONArray());
                    // The samples arrive together at install. Retain their shelf order for ties.
                    long added = Math.max(0, installedAt - i);
                    for (int j = 0; j < ids.length(); j++) {
                        JSONObject t = samples.getJSONObject(ids.getString(j));
                        appendTrack(allTracks, album, t, added);
                    }
                    albums.put(album.getString("id"), album);
                }
            }
            for (Iterator<String> keys = tracks.keys(); keys.hasNext();) {
                JSONObject t = tracks.getJSONObject(keys.next());
                String albumId = t.getString("albumId");
                JSONObject album = albums.get(albumId);
                if (album == null) {
                    album = new JSONObject().put("id", albumId).put("title", t.optString("album"))
                            .put("artist", t.optString("albumArtist")).put("year", t.optInt("year", 0)).put("cover", "")
                            .put("color", COLORS[(albumId.hashCode() & Integer.MAX_VALUE) % COLORS.length])
                            .put("tracks", new JSONArray());
                    albums.put(albumId, album);
                }
                appendTrack(allTracks, album, t, t.getLong("addedAt"));
            }
            return new JSONObject().put("complete", true).put("samplesRemoved", samplesRemoved)
                    .put("tracks", allTracks).put("albums", new JSONArray(albums.values()))
                    .put("lyricsOverrides", overrides).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private void appendTrack(JSONArray output, JSONObject album, JSONObject source, long added) throws JSONException {
        JSONObject t = new JSONObject(source.toString());
        String id = t.getString("id");
        long count = playCounts.optLong(id, 0);
        t.put("addedAt", added).put("playCount", count);
        if (overrides.has(id)) t.put("lyrics", overrides.getJSONArray(id));
        output.put(t);
        album.getJSONArray("tracks").put(id);
        album.put("addedAt", Math.max(added, album.optLong("addedAt", 0)));
        album.put("playCount", album.optLong("playCount", 0) + count);
        if (album.optString("cover").isEmpty()) album.put("cover", t.optString("cover"));
    }

    synchronized JSONObject imported(String id) { return tracks.optJSONObject(id); }

    synchronized JSONObject available(String id) {
        JSONObject imported = tracks.optJSONObject(id);
        return imported != null || samplesRemoved ? imported : samples.optJSONObject(id);
    }

    synchronized boolean previouslyCounted(String id) {
        return id.equals(store.getString("countedSelection", ""));
    }

    synchronized boolean recordStart(String id) {
        if (available(id) == null) return false;
        try { playCounts.put(id, playCounts.optLong(id) + 1L); }
        catch (JSONException e) { throw new IllegalStateException(e); }
        store.edit().putString("playCounts", playCounts.toString()).putString("countedSelection", id).apply();
        return true;
    }

    synchronized void finishedSelection(String id) {
        if (previouslyCounted(id)) store.edit().remove("countedSelection").apply();
    }

    synchronized boolean removeSamples() {
        if (samplesRemoved) return false;
        try {
            JSONObject retainedLyrics = new JSONObject(overrides.toString());
            JSONObject retainedCounts = new JSONObject(playCounts.toString());
            for (Iterator<String> ids = samples.keys(); ids.hasNext();) {
                String id = ids.next();
                retainedLyrics.remove(id);
                retainedCounts.remove(id);
            }
            SharedPreferences.Editor edit = store.edit().putBoolean("samplesRemoved", true)
                    .putString("overrides", retainedLyrics.toString()).putString("playCounts", retainedCounts.toString());
            if (samples.has(store.getString("countedSelection", ""))) edit.remove("countedSelection");
            if (!edit.commit()) throw new IllegalStateException("无法保存示例音乐移除状态");
            samplesRemoved = true;
            overrides = retainedLyrics;
            playCounts = retainedCounts;
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return true;
    }

    private static String digest(String raw) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(raw.getBytes("UTF-8"));
        StringBuilder hex = new StringBuilder();
        for (int i=0; i<12; i++) hex.append(String.format(Locale.ROOT,"%02x", bytes[i] & 255));
        return hex.toString();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name!=null && !name.isEmpty()) return name.replaceFirst("\\.[^.]+$", "");
            }
        } catch (RuntimeException ignored) {}
        return "未命名音轨";
    }

    private static String meta(MediaMetadataRetriever r, int key, String fallback) {
        String value = r.extractMetadata(key);
        return value==null || value.trim().isEmpty() ? fallback : value.trim();
    }

    private static int year(String value) {
        Matcher year = Pattern.compile("(?:19|20)\\d{2}").matcher(value);
        return year.find() ? Integer.parseInt(year.group()) : 0;
    }

    boolean add(Uri uri) throws Exception {
        synchronized (importLock) { return importAudio(uri); }
    }

    private boolean importAudio(Uri uri) throws Exception {
        if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported provider");
        String id = "local-" + digest(uri.toString());
        if (imported(id) != null) return false;
        String source = uri.toString();
        File copy = null;
        try { ctx.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException unsupported) {
            File imports = new File(ctx.getFilesDir(), "imports");
            imports.mkdirs();
            copy = new File(imports, id);
            try (InputStream in=ctx.getContentResolver().openInputStream(uri); FileOutputStream out=new FileOutputStream(copy)) {
                if (in==null) throw new IOException("Empty document");
                transfer(in, out);
            } catch(Exception ex) { copy.delete(); throw ex; }
            source = Uri.fromFile(copy).toString();
        }

        JSONObject track = new JSONObject();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (copy == null) r.setDataSource(ctx,uri); else r.setDataSource(copy.getPath());
            if (!"yes".equalsIgnoreCase(meta(r, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "")))
                throw new IOException("No audio track");
            String title = meta(r,MediaMetadataRetriever.METADATA_KEY_TITLE, displayName(uri));
            String artist = meta(r,MediaMetadataRetriever.METADATA_KEY_ARTIST, "未知艺人");
            String album = meta(r,MediaMetadataRetriever.METADATA_KEY_ALBUM, "未归档专辑");
            String albumArtist = meta(r,MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, artist);
            String albumId = "album-" + digest(album+"\n"+albumArtist);
            String cover = "";
            try {
                File art = new File(artwork, albumId + ".jpg");
                if (!art.isFile()) {
                    byte[] picture = r.getEmbeddedPicture();
                    if (picture != null) saveCover(art,picture);
                }
                if (art.isFile()) cover = COVER_BASE + art.getName();
            } catch (Exception ignored) {}
            track.put("id",id).put("uri",source).put("title",title).put("artist",artist).put("album",album)
                    .put("albumArtist",albumArtist).put("albumId",albumId)
                    .put("year",year(meta(r,MediaMetadataRetriever.METADATA_KEY_YEAR,meta(r,MediaMetadataRetriever.METADATA_KEY_DATE,""))))
                    .put("cover",cover).put("lyrics",new JSONArray()).put("demo",false);
            long duration = Long.parseLong(meta(r,MediaMetadataRetriever.METADATA_KEY_DURATION, "0"));
            track.put("duration",duration/1000d);
        } catch(Exception ex) {
            if (copy != null) copy.delete();
            else try {ctx.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            throw ex;
        } finally { r.release(); }
        synchronized(this) {
            long addedAt = Math.max(System.currentTimeMillis(), lastAddedAt + 1);
            track.put("addedAt", addedAt);
            tracks.put(id,track);
            if (!store.edit().putString("tracks", tracks.toString()).commit()) {
                tracks.remove(id);
                if (copy != null) copy.delete();
                else try { ctx.getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException ignored) {}
                throw new IOException("无法保存导入的音乐");
            }
            lastAddedAt = addedAt;
        }
        return true;
    }

    static void transfer(InputStream in, FileOutputStream out) throws IOException {
        byte[] bytes=new byte[65536];
        int read;
        while ((read=in.read(bytes))!=-1) out.write(bytes,0,read);
    }

    private static void saveCover(File art, byte[] picture) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        options.inSampleSize = 1;
        BitmapFactory.decodeByteArray(picture,0,picture.length,options);
        if (options.outWidth<=0 || options.outHeight<=0) return;
        while (Math.max(options.outWidth,options.outHeight)/(long)options.inSampleSize > 900) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap bitmap = BitmapFactory.decodeByteArray(picture,0,picture.length,options);
        if (bitmap==null) return;
        File temp = new File(art.getParentFile(), art.getName()+".part");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG,88,out)) throw new IOException("Artwork compression");
        } finally { bitmap.recycle(); }
        if (!temp.renameTo(art)) temp.delete();
    }

    int addLyrics(String id, Uri uri) throws Exception {
        if (id == null || id.length() > 256 || !"content".equals(uri.getScheme())) throw new IOException();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            byte[] buf = new byte[8192];
            int count;
            while ((count=in.read(buf))!=-1) {
                if (out.size()+count > 2*1024*1024) throw new IOException("Lyrics too large");
                out.write(buf,0,count);
            }
        }
        byte[] raw = out.toByteArray();
        String encoding = "UTF-8";
        if (raw.length>=2 && raw[0]==(byte)0xff && raw[1]==(byte)0xfe) encoding="UTF-16LE";
        if (raw.length>=2 && raw[0]==(byte)0xfe && raw[1]==(byte)0xff) encoding="UTF-16BE";
        String body = new String(raw,encoding);
        if (encoding.equals("UTF-8") && body.contains("\ufffd")) body=new String(raw,Charset.forName("GB18030"));
        Matcher offset = OFFSET.matcher(body);
        long delta = offset.find() ? Long.parseLong(offset.group(1)) : 0;
        TreeMap<Long,List<String>> rows = new TreeMap<>();
        for (String line:body.split("\\r?\\n|\\r")) {
            Matcher times = TIME.matcher(line);
            List<Long> stamps = new ArrayList<>();
            int end=0;
            while(times.find()) {
                long ms = (60*Long.parseLong(times.group(1)) + Long.parseLong(times.group(2))) * 1000;
                if(times.group(3)!=null) ms += Integer.parseInt((times.group(3)+"00").substring(0,3));
                stamps.add(Math.max(0,ms-delta));
                end=times.end();
            }
            String content=line.substring(end).trim();
            if(content.isEmpty()) continue;
            for (Long stamp:stamps) {
                List<String> lines=rows.get(stamp);
                if (lines==null) { lines=new ArrayList<>(); rows.put(stamp, lines); }
                if (!lines.contains(content)) lines.add(content);
            }
        }
        if(rows.isEmpty()) throw new IOException("缺少歌词时间戳");
        JSONArray parsed = new JSONArray();
        for (Long stamp:rows.keySet()) {
            List<String> lines = rows.get(stamp);
            parsed.put(new JSONArray().put(stamp/1000d).put(lines.get(0))
                    .put(lines.size()>1 ? lines.get(1) : "").put(lines.size()>2 ? lines.get(2) : ""));
        }
        synchronized(this) {
            if (available(id) == null) throw new IOException("歌曲已从音乐库移除");
            overrides.put(id,parsed);
            JSONObject t = tracks.optJSONObject(id);
            if (t!=null) t.put("lyrics",parsed);
            store.edit().putString("overrides",overrides.toString()).putString("tracks",tracks.toString()).commit();
        }
        return parsed.length();
    }
}
