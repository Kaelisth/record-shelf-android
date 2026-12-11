package studio.shelf.player;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.LinkedHashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PlayerActivity extends Activity {
    private static final int AUDIO=31, LYRICS=32;
    private static final String INDEX="file:///android_asset/index.html";
    private static final ExecutorService IMPORTS=Executors.newSingleThreadExecutor();
    private static boolean rendererFailed;
    private final Rect cutoutPixels = new Rect();
    private volatile String cutoutCss = "[0,0,0,0]";
    private FrameLayout root;
    private NativePlayer nativeUI;
    private WebView web;
    private Playback player;
    private LocalLibrary local;
    private String lyricsFor="";
    private boolean pendingPicker;
    private boolean pageReady;
    private boolean uiReady;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        player=Playback.get(this);
        player.activity=new java.lang.ref.WeakReference<>(this);
        local=LocalLibrary.get(this);
        lyricsFor=saved==null?"":saved.getString("lyricsFor","");
        pendingPicker=saved!=null && saved.getBoolean("pendingPicker");
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        configureWindow();
        root=new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(11,11,13));
        if(Build.VERSION.SDK_INT>=28)root.setOnApplyWindowInsetsListener((view,insets)->{
            updateCutout(insets.getDisplayCutout());
            return insets;
        });
        setContentView(root);
        immersive();
        root.requestApplyInsets();
        if(rendererFailed || referenceEmulator()) {
            showNative();
        } else {
            try { openWeb(); }
            catch(RuntimeException | LinkageError unavailable){rendererFailed=true;showNative();}
        }
    }
    private static boolean referenceEmulator(){
        if(!("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE)))return false;
        for(String abi:Build.SUPPORTED_ABIS)if("x86".equals(abi) || "x86_64".equals(abi))return true;
        return false;
    }
    private void closeWeb(){
        WebView old=web;
        web=null;
        pageReady=false;
        uiReady=false;
        if(old!=null){
            if(old.getParent()==root)root.removeView(old);
            old.destroy();
        }
    }
    private void showNative(){
        closeWeb();
        if(nativeUI!=null || isFinishing() || isDestroyed())return;
        nativeUI=new NativePlayer(this);
        nativeUI.setPadding(cutoutPixels.left,cutoutPixels.top,cutoutPixels.right,cutoutPixels.bottom);
        root.addView(nativeUI,new FrameLayout.LayoutParams(-1,-1));
    }
    private void openWeb(){
        web=new WebView(this);
        root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        web.setBackgroundColor(Color.rgb(11,11,13));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setBlockNetworkLoads(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        web.addJavascriptInterface(new Bridge(),"AndroidHost");
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
            @Override public void onPageFinished(WebView v,String url){
                if(v!=web)return;
                pageReady=INDEX.equals(url);
                if(pageReady)applyWebCutout();
                if(pageReady && !uiReady)root.postDelayed(()->{
                    if(v!=web || uiReady || isFinishing() || isDestroyed())return;
                    v.evaluateJavascript("Boolean(document.querySelector('#mini .m-info'))",exists->{
                        if(v!=web || uiReady || isFinishing() || isDestroyed())return;
                        if("true".equals(exists))uiReady=true;
                        else if("false".equals(exists)){rendererFailed=true;showNative();}
                    });
                },3000);
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(v==web){rendererFailed=true;showNative();}
                return true;
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error){
                if(v==web && req.isForMainFrame() && INDEX.equals(req.getUrl().toString()))
                    root.post(()->{if(v==web){rendererFailed=true;showNative();}});
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri uri=req.getUrl();
                String path=uri.getPath();
                if("https".equals(uri.getScheme()) && LocalLibrary.COVER_HOST.equals(uri.getEncodedAuthority())){
                    String name=uri.getLastPathSegment();
                    if(name!=null && ("/"+name).equals(path) && name.matches(LocalLibrary.COVER_NAME)){
                        try{return new WebResourceResponse("image/jpeg",null,new FileInputStream(new File(local.artwork,name)));}
                        catch(Exception ignored){}
                    }
                    return blocked();
                }
                if("file".equals(uri.getScheme()) && path!=null && path.startsWith("/android_asset/") && !path.contains(".."))return null;
                return blocked();
            }
        });
        final WebView starting = web;
        web.loadUrl(INDEX);
        root.postDelayed(() -> {
            if (web == starting && !uiReady && !isFinishing() && !isDestroyed()) {
                rendererFailed = true;
                showNative();
            }
        }, 15000);
    }
    private static WebResourceResponse blocked(){
        return new WebResourceResponse("text/plain","utf-8",new ByteArrayInputStream(new byte[0]));
    }
    private void configureWindow() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(params);
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
    }

    private void updateCutout(DisplayCutout cutout) {
        if (cutout == null) cutoutPixels.setEmpty();
        else cutoutPixels.set(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
        if (nativeUI != null) nativeUI.setPadding(cutoutPixels.left,cutoutPixels.top,
                cutoutPixels.right,cutoutPixels.bottom);

        // With a device-width viewport at scale 1, a CSS pixel is one display dp.
        float scale = getResources().getDisplayMetrics().density;
        String css = "[" + cutoutPixels.left/scale + "," + cutoutPixels.top/scale + ","
                + cutoutPixels.right/scale + "," + cutoutPixels.bottom/scale + "]";
        if (!css.equals(cutoutCss)) {
            cutoutCss = css;
            if (web != null && (uiReady || pageReady)) applyWebCutout();
        }
    }

    private void applyWebCutout() {
        web.evaluateJavascript("window.applyCutoutInsets && window.applyCutoutInsets(" + cutoutCss + ")", null);
    }

    private void immersive(){
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
                return;
            }
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus)immersive();
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        configureWindow();
        immersive();
        root.requestApplyInsets();
    }
    @Override public void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putString("lyricsFor",lyricsFor);
        state.putBoolean("pendingPicker",pendingPicker);
    }
    void event(String script){
        if(nativeUI!=null) {
            if("App.libraryChanged()".equals(script) || "App.lyricsChanged()".equals(script))nativeUI.libraryChanged();
            else if("App.playCountsChanged()".equals(script)) nativeUI.playCountsChanged();
            else {
                if("App.mediaError()".equals(script))toast("无法播放此音频");
                nativeUI.tick();
            }
            return;
        }
        if(web!=null && pageReady)web.evaluateJavascript("if(window.App){"+script+"}",null);
    }
    private void toast(String msg){
        if(!isDestroyed())Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();
    }
    String albumSort() {
        return getSharedPreferences("native_ui", MODE_PRIVATE).getString("albumSort", "title");
    }
    void setAlbumSort(String mode) {
        if ("title".equals(mode) || "frequent".equals(mode) || "recent".equals(mode)) {
            getSharedPreferences("native_ui", MODE_PRIVATE).edit().putString("albumSort", mode).apply();
        }
    }
    void removeSamples() {
        boolean changed;
        try {
            changed = local.removeSamples();
        } catch (IllegalStateException writeFailed) {
            event("App.libraryChanged()");
            toast("未能保存更改，请重试");
            return;
        }
        player.onLibraryChanged();
        event("App.libraryChanged()");
        toast(changed ? "已删除全部示例音乐" : "没有可删除的示例音乐");
    }
    private final class Bridge {
        @JavascriptInterface public void uiReady(){runOnUiThread(()->{if(web!=null)uiReady=true;});}
        @JavascriptInterface public String cutoutInsets(){return cutoutCss;}
        @JavascriptInterface public String clientState(){
            return getSharedPreferences("native_ui",MODE_PRIVATE).getString("session","");
        }
        @JavascriptInterface public void saveClientState(String json){
            if(json==null || json.length()>524288)return;
            try {
                new JSONObject(json);
                getSharedPreferences("native_ui",MODE_PRIVATE).edit().putString("session",json).apply();
            } catch(org.json.JSONException ignored){}
        }
        @JavascriptInterface public String library(){return local.snapshot();}
        @JavascriptInterface public String albumSort(){return PlayerActivity.this.albumSort();}
        @JavascriptInterface public void setAlbumSort(String mode){PlayerActivity.this.setAlbumSort(mode);}
        @JavascriptInterface public void removeSamples(){runOnUiThread(PlayerActivity.this::removeSamples);}
        @JavascriptInterface public String status(){return player.status();}
        @JavascriptInterface public void pickAudio(){runOnUiThread(()->openPicker(AUDIO,""));}
        @JavascriptInterface public void pickLyrics(String id){runOnUiThread(()->openPicker(LYRICS,id));}
        @JavascriptInterface public void playTrack(String json,double seconds,boolean start){
            runOnUiThread(()->{
                try{player.select(new JSONObject(json),seconds,start);}
                catch(Exception malformed){event("App.mediaError()");}
            });
        }
        @JavascriptInterface public void setPlaying(boolean play){runOnUiThread(()->player.setPlaying(play));}
        @JavascriptInterface public void seek(double pos){runOnUiThread(()->player.seek(pos));}
        @JavascriptInterface public void setVolume(double v){runOnUiThread(()->player.volume(v));}
        @JavascriptInterface public void updateQueue(String json,String repeat,boolean shuffle){
            runOnUiThread(()->player.queue(json,repeat,shuffle));
        }
    }
    void pickAudioNative(){openPicker(AUDIO,"");}
    void pickLyricsNative(String id){openPicker(LYRICS,id);}
    private void openPicker(int type,String id){
        if(pendingPicker || isFinishing() || isDestroyed())return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        if(type==AUDIO){
            intent.setType("audio/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        }else{
            lyricsFor=id;
            intent.setType("*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try{pendingPicker=true;startActivityForResult(intent,type);}
        catch(RuntimeException ex){pendingPicker=false;toast("系统文件选择器不可用");}
    }
    @Override public void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=AUDIO && code!=LYRICS)return;
        pendingPicker=false;
        if(result!=RESULT_OK || data==null)return;
        LinkedHashSet<Uri> items=new LinkedHashSet<>();
        ClipData multi=data.getClipData();
        if(multi!=null)for(int i=0;i<multi.getItemCount();i++){
            Uri uri=multi.getItemAt(i).getUri();if(uri!=null)items.add(uri);
        }
        if(data.getData()!=null)items.add(data.getData());
        final String id=lyricsFor;
        IMPORTS.execute(()->{
            int added=0, failed=0;
            for(Uri uri:items){
                try{
                    if(code==AUDIO){if(local.add(uri))added++;}
                    else{local.addLyrics(id,uri);added++;}
                }catch(Exception ex){failed++;}
            }
            final int count=added, errors=failed;
            player.main.post(()->{
                PlayerActivity ui=player.activity.get();
                if(ui==null)return;
                if(code==LYRICS){
                    if(count>0){ui.event("App.lyricsChanged()");ui.toast("已导入歌词");}
                    else ui.toast("请选取带时间戳的 LRC 歌词文件");
                }else{
                    ui.event("App.libraryChanged()");
                    if(count>0)ui.toast("已导入 "+count+" 首"+(errors>0?"，"+errors+" 个文件无法读取":""));
                    else if(errors>0)ui.toast("无法读取所选音频");
                    else ui.toast("所选音频已在资料库中");
                }
            });
        });
    }
    @Override public void onBackPressed(){
        if(nativeUI!=null){if(!nativeUI.back())super.onBackPressed();return;}
        if(web==null || !pageReady){super.onBackPressed();return;}
        WebView origin=web;
        web.evaluateJavascript("Boolean(window.App && App.back && App.back())",value->{
            if(web==origin && !"true".equals(value) && !isFinishing())finish();
        });
    }
    @Override public void onDestroy(){
        if(player.activity.get()==this)player.activity.clear();
        closeWeb();
        if(nativeUI!=null){root.removeView(nativeUI);nativeUI=null;}
        super.onDestroy();
    }
}
