package studio.shelf.player;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class NativePlayer extends FrameLayout {
    private static final int SHELF_BACKGROUND = 0xff0b0b0d;
    private final LyricAtmosphere atmosphere = new LyricAtmosphere();
    final PlayerActivity activity;
    JSONArray tracks = new JSONArray();
    JSONArray albums = new JSONArray();
    private final Map<String,JSONObject> tracksById = new HashMap<>();
    private final Map<String,JSONObject> albumsById = new HashMap<>();
    private final LinkedHashSet<String> favorites = new LinkedHashSet<>();
    private final SharedPreferences prefs;
    private final Playback audio;
    private final LocalLibrary library;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean samplesRemoved;
    private boolean sortReversed;
    private JSONObject current = new JSONObject();
    private boolean isPlaying;
    private boolean random;
    private int loop;
    private double elapsed, length, level;
    private long savedAt;
    private NativeShelf shelf;
    private NativeNowPlaying player;
    private boolean expanded;
    private static final ExecutorService loader = Executors.newFixedThreadPool(2);
    private static final LruCache<String,Bitmap> images = new LruCache<String,Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private final Runnable pulse = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            tick();
            handler.postDelayed(this,320);
        }
    };

    NativePlayer(PlayerActivity context) {
        super(context);
        activity = context;
        setBackgroundColor(SHELF_BACKGROUND);
        prefs = context.getSharedPreferences("native_ui",Context.MODE_PRIVATE);
        audio = Playback.get(context);
        library = LocalLibrary.get(context);
        JSONObject saved = json(prefs.getString("session","{}"));
        level = saved.optDouble("volume",.78);
        loop = Math.max(0,Math.min(2,saved.optInt("repeat",0)));
        random = saved.optBoolean("shuffle");
        sortReversed = saved.optBoolean("albumSortReversed");
        JSONArray liked = saved.optJSONArray("favorites");
        if (liked!=null) for(int i=0;i<liked.length();i++) favorites.add(liked.optString(i));
        readLibrary();
        if (!tracksById.containsKey(audio.trackId())) audio.volume(level);
        selectAvailable(saved.optString("trackId","demo-moon"),saved.optDouble("position",0));
        synchronizeQueue();
        sample();
        shelf = new NativeShelf(this);
        addView(shelf,new LayoutParams(-1,-1));
    }

    private static JSONObject json(String value) {
        try {return new JSONObject(value);} catch(Exception e) {return new JSONObject();}
    }

    private static JSONArray index(JSONArray items, Map<String,JSONObject> byId) {
        byId.clear();
        if (items == null) return new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            if (item.optString("cover").isEmpty()) {
                try { item.put("cover","art/record.png"); }
                catch (JSONException invalid) { throw new IllegalStateException(invalid); }
            }
            byId.put(item.optString("id"), item);
        }
        return items;
    }

    private void readLibrary() {
        JSONObject snapshot = json(library.snapshot());
        albums = index(snapshot.optJSONArray("albums"), albumsById);
        tracks = index(snapshot.optJSONArray("tracks"), tracksById);
        samplesRemoved = snapshot.optBoolean("samplesRemoved");
        favorites.retainAll(tracksById.keySet());
    }

    /** Preserve an existing media session and only prepare a track if its selection disappeared. */
    private void selectAvailable(String preferred, double position) {
        JSONObject active = tracksById.get(audio.trackId());
        if (active != null) { current = active; return; }
        JSONObject choice = tracksById.get(preferred);
        if (choice == null) {
            choice = tracks.optJSONObject(0);
            position = 0;
        }
        if (choice == null) {
            current = new JSONObject();
        } else {
            current = choice;
            audio.select(current,position,false);
        }
    }

    private void synchronizeQueue() { audio.queue(tracks.toString(),String.valueOf(loop),random); }

    void libraryChanged() {
        readLibrary();
        synchronizeQueue();
        selectAvailable(current.optString("id"),elapsed);
        sample();
        if (tracks.length() == 0 && expanded) closePlayer(); else render();
        save();
    }

    void playCountsChanged() {
        readLibrary();
        sample();
        if (!expanded && shelf != null) shelf.playCountsChanged();
    }

    boolean hasSamples() { return !samplesRemoved; }
    void removeSamples() { activity.removeSamples(); }
    String albumSort() { return activity.albumSort(); }
    boolean reversed() { return sortReversed; }
    void setAlbumSort(String mode, boolean reverse) {
        activity.setAlbumSort(mode);
        sortReversed = reverse;
        save();
    }
    int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    JSONObject album(String id) { JSONObject a=albumsById.get(id); return a==null ? new JSONObject():a; }
    JSONObject track() {return current;}
    boolean playing() {return isPlaying;}
    double position() {return elapsed;}
    double duration() {return length;}
    double volume() {return level;}
    boolean shuffle() {return random;}
    int repeat() {return loop;}
    boolean isFavorite(String id) {return favorites.contains(id);}
    String time(double sec) {int s=Math.max(0,(int)sec);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}

    private void sample() {
        JSONObject s=json(audio.status());
        JSONObject t=tracksById.get(s.optString("trackId"));
        if(t!=null) current=t;
        else if(tracks.length()==0) {
            isPlaying=false; elapsed=length=0; level=s.optDouble("volume",level); return;
        }
        isPlaying=s.optBoolean("playing");
        elapsed=s.optDouble("position",0);
        length=s.optDouble("duration",0);
        if(length<=0) length=current.optDouble("duration",0);
        level=s.optDouble("volume",level);
    }
    void tick() {
        if(shelf==null) return;
        String id=current.optString("id");
        sample();
        if(!id.equals(current.optString("id"))) render();
        else if(expanded && player!=null) player.tick();
        else shelf.tick();
        long now=android.os.SystemClock.elapsedRealtime();
        if(isPlaying && now-savedAt>=3500) save();
    }
    private void render() {
        if(expanded && player!=null) player.render();
        else if(shelf!=null) shelf.render();
    }

    private void save() {
        savedAt=android.os.SystemClock.elapsedRealtime();
        try {
            JSONObject state = new JSONObject().put("trackId",current.optString("id")).put("position",elapsed)
                .put("duration",length).put("volume",level).put("repeat",loop).put("shuffle",random)
                .put("playing",isPlaying).put("favorites",new JSONArray(favorites))
                .put("albumSortReversed",sortReversed);
            prefs.edit().putString("session",state.toString()).apply();
        } catch(JSONException ignored) {}
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow(); handler.removeCallbacks(pulse); handler.post(pulse);
    }
    @Override protected void onDetachedFromWindow(){
        handler.removeCallbacks(pulse); sample(); save(); super.onDetachedFromWindow();
    }

    void showPlayer() {
        if(expanded || tracks.length()==0) return;
        expanded=true; setBackground(atmosphere); shelf.setVisibility(View.GONE);
        if(player==null) {
            player=new NativeNowPlaying(this);addView(player,new LayoutParams(-1,-1));
        } else player.setVisibility(View.VISIBLE);
        sample();player.render();
    }
    void closePlayer() {
        expanded=false;
        setBackgroundColor(SHELF_BACKGROUND);
        if(player!=null) player.setVisibility(View.GONE);
        shelf.setVisibility(View.VISIBLE);shelf.render();
    }
    boolean back() {
        if(expanded){if(player!=null && player.back()) return true;closePlayer();return true;}
        return shelf!=null && shelf.back();
    }
    void play(String id) {
        JSONObject t=tracksById.get(id);
        if(t==null) return;
        if(id.equals(audio.trackId())) audio.setPlaying(true); else audio.select(t,0,true);
        sample(); render(); save();
    }
    void toggle(){if(tracks.length()==0)return;audio.setPlaying(!audio.active());sample();tick();save();}
    void skip(int dir){if(tracks.length()==0)return;audio.step(dir<0?-1:1,false);sample();render();save();}
    void seek(double sec){if(tracks.length()==0)return;audio.seek(sec);sample();tick();save();}
    void setVolume(double fraction){audio.volume(Math.max(0,Math.min(1,fraction)));sample();tick();save();}
    void toggleFavorite(){
        String id=current.optString("id");
        if(id.isEmpty())return;
        if(!favorites.remove(id))favorites.add(id);
        render();save();
    }
    void toggleShuffle(){random=!random;synchronizeQueue();render();save();notice(random?"随机播放":"顺序播放");}
    void cycleRepeat(){loop=(loop+1)%3;synchronizeQueue();render();save();notice(new String[]{"顺序播放","列表循环","单曲循环"}[loop]);}
    void importAudio(){activity.pickAudioNative();}
    void importLyrics(){if(tracks.length()>0)activity.pickLyricsNative(current.optString("id"));}
    private void notice(String text){Toast.makeText(activity,text,Toast.LENGTH_SHORT).show();}
    private AlertDialog.Builder dialog(String title){return new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert).setTitle(title);}
    void albumMenu(String id){
        JSONObject a=albumsById.get(id);
        if(a!=null) trackList(a.optString("title"),a.optJSONArray("tracks"));
    }
    void queue(){
        if(tracks.length()==0)return;
        JSONArray ids=new JSONArray();
        for(int i=0;i<tracks.length();i++) ids.put(tracks.optJSONObject(i).optString("id"));
        trackList("播放队列",ids);
    }
    private void trackList(String title,JSONArray ids){
        if(ids==null) return;
        String[] labels=new String[ids.length()];
        for(int i=0;i<labels.length;i++){
            JSONObject t=tracksById.get(ids.optString(i));
            labels[i]=t==null?"":(t.optString("id").equals(current.optString("id"))?"♪  ":"")+t.optString("title")+"\n"+t.optString("artist")+(t.optBoolean("demo")?" · 界面试听":"");
        }
        dialog(title).setItems(labels,(d,i)->play(ids.optString(i))).setNegativeButton("关闭",null).show();
    }
    void trackMenu() {
        if(tracks.length()==0)return;
        String[] items={"查看专辑",isFavorite(current.optString("id"))?"取消收藏":"收藏歌曲","导入 LRC 歌词","导入本地音乐"};
        AlertDialog.Builder b=dialog(current.optString("title"));
        b.setItems(items,(d,i)->{switch(i){
            case 0:albumMenu(current.optString("albumId"));break;
            case 1:toggleFavorite();break;
            case 2:importLyrics();break;
            case 3:importAudio();break;
        }});
        if(current.optBoolean("demo"))b.setNeutralButton("试听信息",(d,i)->dialog("界面试听").setMessage("正在试听原创器乐《"+current.optString("demoTitle")+"》。此处的曲名、艺人和封面沿用参考图。").setPositiveButton("关闭",null).show());
        b.setNegativeButton("关闭",null).show();
    }
    void volumeMenu() {
        SeekBar bar=new SeekBar(activity);bar.setMax(100);bar.setProgress((int)Math.round(level*100));
        bar.setPadding(dp(24),dp(16),dp(24),dp(16));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int value,boolean user){if(user)setVolume(value/100d);}
        });
        dialog("音量").setView(bar).setPositiveButton("关闭",null).show();
    }

    void art(ImageView image,String cover) {
        String path=(cover==null || cover.isEmpty())?"art/record.png":cover;
        int side=image.getLayoutParams()==null?0:image.getLayoutParams().width;
        int sample=side>0 && side<dp(75)?8:1;
        String key=path+"#"+sample;
        image.setTag(key); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap hit=images.get(key);
        if(hit!=null){image.setImageBitmap(hit);return;}
        image.setImageDrawable(null);
        final WeakReference<ImageView> ref=new WeakReference<>(image);
        loader.execute(()->{
            Bitmap bmp=images.get(key);
            if(bmp==null){
                try(InputStream in=openArt(path)){
                    BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=sample;o.inPreferredConfig=Bitmap.Config.RGB_565;
                    bmp=BitmapFactory.decodeStream(in,null,o);
                }catch(IOException ignored){}
                if(bmp!=null)images.put(key,bmp);
            }
            final Bitmap loaded=bmp;
            if(loaded!=null) handler.post(()->{ImageView v=ref.get();if(v!=null && key.equals(v.getTag()))v.setImageBitmap(loaded);});
        });
    }
    private InputStream openArt(String path) throws IOException {
        if(path.startsWith(LocalLibrary.COVER_BASE)){
            String name=path.substring(LocalLibrary.COVER_BASE.length());
            if(name.matches(LocalLibrary.COVER_NAME))return new FileInputStream(new File(library.artwork,name));
        } else if(path.matches("art/[A-Za-z0-9._-]+"))return activity.getAssets().open(path);
        throw new IOException("Unknown cover");
    }
}
