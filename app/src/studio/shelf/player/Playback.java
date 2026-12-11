package studio.shelf.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.Random;

final class Playback {
    private static Playback instance;
    static Playback get(Context ctx) {
        if (instance == null) instance = new Playback(ctx.getApplicationContext());
        return instance;
    }
    private final Context ctx;
    private final LocalLibrary library;
    private boolean counted;
    final Handler main = new Handler(Looper.getMainLooper());
    final MediaSession session;
    final AudioManager audio;
    private final AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private AudioFocusRequest focusRequest;
    private boolean focused, resumeOnGain, duck, serviceRequested;
    private boolean ready, wanted, seeking;
    private long seekTarget = -1;
    private MediaPlayer mp;
    WeakReference<PlayerActivity> activity = new WeakReference<>(null);
    PlaybackService service;
    private JSONObject current = new JSONObject();
    private JSONArray queue = new JSONArray();
    private int repeat;
    private boolean shuffle;
    private final Random random = new Random();
    private volatile String id="";
    private volatile long duration, basePosition, baseTime;
    private volatile boolean playing, loading;
    private volatile float volume;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if(mp==null || !playing) return;
            sample();
            main.postDelayed(this,600);
        }
    };
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if(change==AudioManager.AUDIOFOCUS_GAIN) {
                focused=true;
                duck=false;
                applyVolume();
                if (resumeOnGain) { resumeOnGain=false; setPlaying(true); }
            } else if (change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                duck=true; applyVolume();
            } else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                resumeOnGain= wanted;
                pause(false);
            } else if(change==AudioManager.AUDIOFOCUS_LOSS) {
                setPlaying(false);
            }
        }
    };

    private Playback(Context context) {
        ctx=context;
        library=LocalLibrary.get(ctx);
        volume=ctx.getSharedPreferences("transport",0).getFloat("volume",0.8f);
        audio=(AudioManager)ctx.getSystemService(Context.AUDIO_SERVICE);
        if(Build.VERSION.SDK_INT>=26) focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs).setOnAudioFocusChangeListener(focus,main).build();
        session=new MediaSession(ctx,"Shelf player");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setPlaybackToLocal(attrs);
        session.setSessionActivity(PlaybackService.openActivity(ctx));
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay(){setPlaying(true);}
            @Override public void onPause(){setPlaying(false);}
            @Override public void onStop(){setPlaying(false);}
            @Override public void onSkipToNext(){step(1,false);}
            @Override public void onSkipToPrevious(){step(-1,false);}
            @Override public void onSeekTo(long pos){seekMs(pos);}
        }, main);
        BroadcastReceiver noisy=new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i){setPlaying(false);}
        };
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33) ctx.registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);
        else ctx.registerReceiver(noisy,filter);
    }

    void event(String js) {
        PlayerActivity host=activity.get();
        if(host!=null) host.event(js);
    }

    void queue(String json,String mode,boolean shuffled) {
        try {
            JSONArray items=new JSONArray(json);
            queue=availableQueue(items);
            repeat=Integer.parseInt(mode);
            shuffle=shuffled;
        } catch(Exception ignored){}
    }

    private JSONArray availableQueue(JSONArray items) {
        JSONArray valid = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject t = items.optJSONObject(i);
            if (t != null && library.available(t.optString("id")) != null) valid.put(t);
        }
        return valid;
    }

    /** Called on the main thread after the durable library edit, before notifying the views. */
    void onLibraryChanged() {
        queue = availableQueue(queue);
        if (id.isEmpty() || library.available(id) != null) return;
        releasePlayer();
        wanted = resumeOnGain = counted = false;
        abandonFocus();
        current = new JSONObject();
        id = "";
        duration = basePosition = 0;
        session.setMetadata(null);
        session.setActive(false);
        PlaybackService previous = service;
        service = null;
        publish();
        if (previous != null) previous.clearNotification();
    }

    void step(int direction, boolean finished) {
        int n=queue.length(), index=-1;
        for(int i=0;i<n;i++){
            JSONObject t=queue.optJSONObject(i);
            if(t!=null && id.equals(t.optString("id"))){index=i;break;}
        }
        if(index<0) {
            if(finished) setPlaying(false);
            event(finished ? "App.ended()" : (direction>0?"App.externalAction('next')":"App.externalAction('prev')"));
            return;
        }
        int next;
        if(finished && repeat==2) next=index;
        else if(shuffle && n>1) next=(index+1+random.nextInt(n-1))%n;
        else next=index+direction;
        if(finished && next>=n && repeat==0) {
            setPlaying(false); return;
        }
        JSONObject t=queue.optJSONObject((next+n)%n);
        if(t!=null) {
            select(t,0,true);
            event("App.nativeTrack("+JSONObject.quote(id)+")");
        }
    }

    private void setSource(MediaPlayer player,JSONObject t) throws Exception {
        String uri=t.optString("uri");
        JSONObject local=library.imported(t.optString("id"));
        if(local!=null) {
            player.setDataSource(ctx,Uri.parse(local.getString("uri")));
            return;
        }
        if(!uri.startsWith("asset:///audio/")) throw new IOException("Unrecognized audio");
        String path=uri.substring(9);
        if(!path.matches("audio/[A-Za-z0-9_ -]+\\.(?:m4a|mp3|aac|ogg|opus|wav|flac)")) throw new IOException("Invalid audio path");
        try (AssetFileDescriptor asset=ctx.getAssets().openFd(path)) {
            player.setDataSource(asset.getFileDescriptor(),asset.getStartOffset(),asset.getLength());
        } catch (IOException compressed) {
            File file=new File(ctx.getCacheDir(),"demo-"+new File(path).getName());
            if(!file.isFile()) {
                File temp=new File(ctx.getCacheDir(),file.getName()+".part");
                try (InputStream in=ctx.getAssets().open(path); FileOutputStream out=new FileOutputStream(temp)){
                    LocalLibrary.transfer(in,out);
                }
                if(!temp.renameTo(file)) throw new IOException("Cannot cache audio");
            }
            player.setDataSource(file.toString());
        }
    }

    void select(JSONObject t,double position,boolean shouldPlay) {
        JSONObject allowed = t == null ? null : library.available(t.optString("id"));
        // Cached UI callbacks can still carry an old sample after its removal.
        if (allowed == null) return;
        boolean restoringCount = !shouldPlay && library.previouslyCounted(allowed.optString("id"));
        releasePlayer();
        current=allowed; id=current.optString("id");
        counted=restoringCount;
        basePosition=millis(position); duration=millis(current.optDouble("duration",0));
        seekTarget=basePosition;
        wanted=shouldPlay; loading=true;
        MediaPlayer p=new MediaPlayer();
        mp=p;
        try {
            p.setAudioAttributes(attrs);
            p.setWakeMode(ctx,PowerManager.PARTIAL_WAKE_LOCK);
            p.setOnErrorListener((source,what,extra)-> {
                if(mp==source) fail();
                return true;
            });
            p.setOnPreparedListener(source->{
                if(mp!=source) return;
                ready=true;
                duration=Math.max(0,source.getDuration());
                loading=false;
                updateMetadata();
                applyVolume();
                if(seekTarget>0) performSeek(seekTarget);
                else {
                    seekTarget=-1;
                    startWhenReady();
                }
                publish();
            });
            p.setOnSeekCompleteListener(source->{
                if(mp!=source) return;
                seeking=false;
                if(seekTarget>=0){performSeek(seekTarget);return;}
                sample(); startWhenReady(); publish();
            });
            p.setOnCompletionListener(source->{
                if(mp!=source) return;
                playing=false; wanted=false; basePosition=duration;
                counted=false;
                library.finishedSelection(id);
                main.removeCallbacks(poll);
                step(1,true);
            });
            setSource(p,current);
            p.prepareAsync();
            if(wanted) requestService();
            publish();
        } catch(Exception ex){ fail(); }
    }

    private void fail() {
        releasePlayer();
        wanted=false;
        abandonFocus();
        publish();
        event("App.mediaError()");
    }

    private static long millis(double seconds) {
        return Double.isNaN(seconds) || Double.isInfinite(seconds) ? 0 : (long)Math.max(0, Math.min(Integer.MAX_VALUE,seconds*1000));
    }

    private void releasePlayer(){
        main.removeCallbacks(poll);
        if(mp!=null){
            MediaPlayer old=mp; mp=null;
            old.setOnCompletionListener(null);
            old.setOnErrorListener(null);
            old.setOnPreparedListener(null);
            old.setOnSeekCompleteListener(null);
            old.release();
        }
        ready=false; seeking=false; seekTarget=-1; loading=false; playing=false;
    }

    void setPlaying(boolean yes){
        if(!yes){resumeOnGain=false; pause(true);return;}
        if(id.isEmpty())return;
        if (mp == null) {
            boolean continuation = counted;
            select(current, basePosition / 1000d, true);
            counted = continuation;
            return;
        }
        if(ready && !playing && basePosition>=duration-60 && duration>0) seekMs(0);
        wanted=true; requestService(); startWhenReady(); publish();
    }

    private void pause(boolean releaseFocus) {
        wanted=false;
        if(mp!=null && ready && playing) {
            try {mp.pause();sample();} catch(IllegalStateException ignored){}
        }
        playing=false;
        main.removeCallbacks(poll);
        if(releaseFocus) abandonFocus();
        publish();
    }

    private void abandonFocus(){
        if(focused){
            if(Build.VERSION.SDK_INT>=26)audio.abandonAudioFocusRequest(focusRequest);
            else audio.abandonAudioFocus(focus);
        }
        focused=false;duck=false;
        applyVolume();
    }

    private void requestService(){
        if(service!=null) {service.promote(); return;}
        if(serviceRequested)return;
        serviceRequested=true;
        Intent start=new Intent(ctx,PlaybackService.class);
        try {
            if(Build.VERSION.SDK_INT>=26)ctx.startForegroundService(start);
            else ctx.startService(start);
        } catch(RuntimeException denied) {
            serviceRequested=false;
            wanted=false;
            event("App.mediaError()");
        }
    }

    void attached(PlaybackService s){
        service=s;serviceRequested=false;
        s.promote();
        startWhenReady(); publish();
    }

    void detached(PlaybackService s){
        if(service!=s) return;
        service=null;serviceRequested=false;
        pause(true);
    }

    private void startWhenReady() {
        if(!ready || !wanted || seeking || service==null || playing || mp==null) return;
        if(!focused) {
            int result=Build.VERSION.SDK_INT>=26 ? audio.requestAudioFocus(focusRequest) :
                    audio.requestAudioFocus(focus,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);
            if(result!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){wanted=false;publish();return;}
            focused=true;
        }
        try {
            applyVolume();
            mp.start();
            sample();
            playing=true;
            session.setActive(true);
            if (!counted && library.recordStart(id)) {
                counted = true;
                main.post(() -> event("App.playCountsChanged()"));
            }
            main.removeCallbacks(poll); main.postDelayed(poll,600);
        } catch(RuntimeException ex){fail();}
    }

    void seek(double seconds){ seekMs(millis(seconds)); }

    private void seekMs(long ms){
        basePosition=Math.max(0,duration>0 ? Math.min(ms,duration) : ms);
        baseTime=SystemClock.elapsedRealtime();
        seekTarget=basePosition;
        if(ready && !seeking) performSeek(seekTarget);
        publish();
    }

    private void performSeek(long ms){
        if(mp==null || !ready)return;
        seekTarget=-1;seeking=true;
        long pos=Math.max(0, Math.min(ms,Math.max(0,duration-1)));
        try{
            if(Build.VERSION.SDK_INT>=26)mp.seekTo(pos,MediaPlayer.SEEK_CLOSEST);
            else mp.seekTo((int)pos);
        }catch(IllegalStateException ex){seeking=false;fail();}
    }

    void volume(double fraction){
        if(Double.isNaN(fraction))return;
        volume=(float)Math.max(0,Math.min(1,fraction));
        ctx.getSharedPreferences("transport",0).edit().putFloat("volume",volume).apply();
        applyVolume();
    }
    private void applyVolume(){
        if(mp!=null && ready) {
            float value=volume*(duck?0.20f:1f);
            try{mp.setVolume(value,value);}catch(IllegalStateException ignored){}
        }
    }

    private void sample(){
        if(mp==null || !ready || seeking)return;
        try{basePosition=mp.getCurrentPosition();baseTime=SystemClock.elapsedRealtime();}catch(IllegalStateException ignored){}
    }

    String status(){
        try{
            long pos=basePosition;
            if(playing)pos+=Math.max(0,SystemClock.elapsedRealtime()-baseTime);
            if(duration>0)pos=Math.min(duration,pos);
            return new JSONObject().put("trackId",id).put("playing",playing).put("position",pos/1000d)
                    .put("duration",duration/1000d).put("volume",(double)volume).put("loading",loading).toString();
        }catch(Exception ex){return "{}";}
    }

    boolean active(){return wanted || playing;}
    boolean sounding(){return playing;}
    String title(){return current.optString("title","唱片架");}
    String artist(){return current.optString("artist","");}
    String trackId(){return id;}
    private void publish(){
        long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|
                PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|
                PlaybackState.ACTION_STOP;
        int state=id.isEmpty() ? PlaybackState.STATE_NONE : loading ? PlaybackState.STATE_BUFFERING :
                playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        if (id.isEmpty()) actions = 0;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                .setState(state,basePosition,playing?1:0,SystemClock.elapsedRealtime()).build());
        if(service!=null)service.refresh();
    }

    private void updateMetadata(){
        MediaMetadata.Builder b=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title())
                .putString(MediaMetadata.METADATA_KEY_ARTIST,artist()).putLong(MediaMetadata.METADATA_KEY_DURATION,duration)
                .putString(MediaMetadata.METADATA_KEY_ALBUM,current.optString("album",""));
        String cover=current.optString("cover");
        try {
            BitmapFactory.Options small=new BitmapFactory.Options();
            small.inSampleSize=2;
            Bitmap art=null;
            if(cover.startsWith(LocalLibrary.COVER_BASE) && cover.substring(LocalLibrary.COVER_BASE.length()).matches(LocalLibrary.COVER_NAME)){
                File f=new File(LocalLibrary.get(ctx).artwork,cover.substring(cover.lastIndexOf('/')+1));
                art=BitmapFactory.decodeFile(f.getPath(),small);
            }else{
                String path=cover.replaceFirst("^file:///android_asset/","").replaceFirst("^\\./","");
                if(path.matches("[a-zA-Z0-9_/-]+\\.(?:jpg|webp|png|jpeg)") && !path.startsWith("/")) {
                    try(InputStream in=ctx.getAssets().open(path)){art=BitmapFactory.decodeStream(in,null,small);}
                }
            }
            if(art!=null)b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,art);
        }catch(Exception ignored){}
        session.setMetadata(b.build());
    }
}
