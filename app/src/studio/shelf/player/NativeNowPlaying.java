package studio.shelf.player;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Locale;

final class NativeNowPlaying extends FrameLayout {
    private static final int INK = 0xfff4dbe2, SECONDARY = 0xc4f8dfe5, LIGHT = 0x29ffdeef;
    private final NativePlayer ui;
    private final SharedPreferences prefs;
    private final HashMap<String, LyricButton> buttons = new HashMap<>();
    private final ImageView art;
    private final TextView title, artist, elapsed, duration, quality, offsetLabel, empty, importButton;
    private final ListView lyrics;
    private final View leading, trailing;
    private final LyricAdapter lyricAdapter;
    private final ThinSlider progress, volume;
    private JSONArray rows;
    private String songId = "", coverPath, previousElapsed = "", previousDuration = "";
    private float scale, lineSize, anchor, offset, transportSize, modeTile;
    private boolean showText, translation, reading, dragging, portrait;
    private Boolean wasPlaying, wasFavorite, wasShuffle;
    private int previousRepeat = -1, active = -1;
    private long browseUntil = 0;
    private double lastVolume = .75;
    private AlertDialog settings;

    NativeNowPlaying(NativePlayer ui) {
        super(ui.getContext());
        this.ui = ui;
        prefs = getContext().getSharedPreferences("lyric-native", Context.MODE_PRIVATE);
        scale = prefs.getFloat("scale", 1);
        showText = prefs.getBoolean("visible", true);
        translation = prefs.getBoolean("translation", true);
        reading = prefs.getBoolean("reading", true);
        setBackground(new LyricAtmosphere());
        setClickable(true);

        art = new ImageView(getContext());
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(rounded(0xff655b7f, dp(7)));
        art.setClipToOutline(true);
        art.setElevation(dp(7));
        art.setContentDescription("专辑封面");
        addView(art);
        title = text(INK, true, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        artist = text(SECONDARY, false, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        elapsed = text(SECONDARY, false, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        duration = text(SECONDARY, false, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        quality = text(SECONDARY, true, Gravity.CENTER);
        quality.setBackground(rounded(LIGHT, dp(3)));
        offsetLabel = text(SECONDARY, false, Gravity.CENTER);
        offsetLabel.setBackground(rounded(LIGHT, dp(3)));
        offsetLabel.setOnClickListener(v -> setOffset(0));
        offsetLabel.setContentDescription("还原歌词时间");

        progress = new ThinSlider(false);
        volume = new ThinSlider(true);
        addView(progress);
        addView(volume);
        button("handle","handle","返回音乐库", ui::closePlayer);
        button("favorite","star","收藏歌曲", () -> { ui.toggleFavorite(); tick(); });
        button("more","more","更多歌曲选项", ui::trackMenu);
        button("shuffle","shuffle","随机播放", () -> { ui.toggleShuffle(); tick(); });
        button("previous","prev","上一首", () -> ui.skip(-1));
        button("toggle","play","播放", () -> { ui.toggle(); tick(); });
        button("next","next","下一首", () -> ui.skip(1));
        button("repeat","repeat","切换循环模式", () -> { ui.cycleRepeat(); tick(); });
        button("mute","mute","静音", () -> {
            if (ui.volume() > .005) { lastVolume = ui.volume(); ui.setVolume(0); }
            else ui.setVolume(lastVolume);
            tick();
        });
        button("loud","volume","最大音量", () -> { ui.setVolume(1); tick(); });
        button("copy","copy","复制当前歌词", this::copy);
        button("translation","lyrics","显示或隐藏译文", () -> setTranslation(!translation));
        button("later","plus","歌词延后半秒", () -> setOffset(offset + .5f));
        button("earlier","minus","歌词提前半秒", () -> setOffset(offset - .5f));
        button("config","sliders","歌词设置", this::showSettings);
        button("display","lyrics","显示或隐藏歌词", () -> {
            showText = !showText;
            prefs.edit().putBoolean("visible",showText).apply();
            layoutControls();
        });
        button("queue","queue","播放队列", ui::queue);

        empty = text(INK,true,Gravity.LEFT | Gravity.CENTER_VERTICAL);
        empty.setText("暂无歌词");
        importButton = text(SECONDARY,false,Gravity.CENTER);
        importButton.setText("导入 LRC 歌词");
        importButton.setBackground(rounded(LIGHT,dp(18)));
        importButton.setOnClickListener(v -> ui.importLyrics());
        lyrics = new ListView(getContext());
        lyrics.setDivider(null);
        lyrics.setSelector(new ColorDrawable(Color.TRANSPARENT));
        lyrics.setCacheColorHint(0);
        lyrics.setVerticalScrollBarEnabled(false);
        lyrics.setOverScrollMode(OVER_SCROLL_NEVER);
        lyrics.setVerticalFadingEdgeEnabled(true);
        lyrics.setFadingEdgeLength(dp(15));
        lyrics.setContentDescription("同步歌词");
        leading = new View(getContext());
        trailing = new View(getContext());
        lyrics.addHeaderView(leading,null,false);
        lyrics.addFooterView(trailing,null,false);
        lyricAdapter = new LyricAdapter();
        lyrics.setAdapter(lyricAdapter);
        lyrics.setOnItemClickListener((p, v, index, id) -> {
            JSONArray line = row(index - 1);
            if (line == null) return;
            browseUntil = 0;
            ui.seek(Math.max(0,line.optDouble(0,0) + offset));
            updateCurrent(line.optDouble(0,0) + offset);
        });
        lyrics.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView lv, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL) browseUntil = SystemClock.uptimeMillis() + 4100;
            }
            @Override public void onScroll(AbsListView lv,int first,int count,int total) {}
        });
        addView(lyrics);
    }

    private int dp(float amount) { return ui.dp(amount); }
    private static int px(float n) { return Math.round(n); }
    private static float clamp(float min, float value, float max) { return Math.min(max,Math.max(min,value)); }
    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }
    private TextView text(int color,boolean bold,int gravity) {
        TextView out = new TextView(getContext());
        out.setTextColor(color);
        out.setIncludeFontPadding(false);
        out.setGravity(gravity);
        out.setSingleLine(true);
        out.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) out.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        addView(out);
        return out;
    }
    private void font(TextView t,float size) { t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size); }
    private void button(String key,String icon,String label,Runnable action) {
        LyricButton b = new LyricButton(getContext(),icon);
        b.setContentDescription(label);
        b.setTint(SECONDARY);
        b.setOnClickListener(v -> action.run());
        buttons.put(key,b);
        addView(b);
    }
    private void place(View v,float left,float top,float width,float height) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.max(1,px(width)),Math.max(1,px(height)),Gravity.TOP | Gravity.LEFT);
        p.leftMargin = px(left);
        p.topMargin = px(top);
        v.setLayoutParams(p);
    }
    private void control(String key,float x,float y,float w,float h,float icon) {
        LyricButton v = buttons.get(key);
        v.setIconSize(icon);
        place(v,x,y,w,h);
    }
    private void tile(String key,int color,float radius,float size) { buttons.get(key).setTile(color,radius,size); }
    private JSONArray row(int index) { return rows == null || index < 0 ? null : rows.optJSONArray(index); }

    void render() {
        JSONObject track = ui.track();
        if (track == null) return;
        String id = track.optString("id"), path = track.optString("cover");
        if (!path.equals(coverPath)) {
            coverPath = path;
            ui.art(art,path);
        }
        title.setText(track.optString("title"));
        artist.setText(track.optString("artist"));
        quality.setText(track.optBoolean("demo") ? "≋ 界面试听" : track.optString("format","本地音频"));
        JSONArray next = track.optJSONArray("lyrics");
        boolean changed = !id.equals(songId) || next != rows;
        if (changed) {
            songId = id;
            rows = next;
            offset = prefs.getFloat("offset." + id,0);
            active = -1;
            browseUntil = 0;
            lyricAdapter.notifyDataSetChanged();
        }
        offsetLabel.setText(offsetText());
        updateVisibility();
        if (changed) post(() -> center(false));
        tick();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        if (w > 0 && h > 0) post(this::layoutControls);
    }

    private void layoutControls() {
        float w = getWidth(), h = getHeight();
        if (w < 1 || h < 1) return;
        portrait = h >= w;
        boolean compact = !portrait && h <= dp(400);
        float side = portrait ? Math.min(Math.min(w*(showText ? .71f : .82f),h*(showText ? .339f : .48f)),dp(500))
              : Math.max(dp(44),Math.min(w*.297f,Math.min(h*(compact ? .55f : .5f),h-dp(compact ? 159 : 151))));
        float edge = portrait ? clamp(dp(23),w*.078f,dp(68)) : w*(showText ? .2255f : .5f) - side/2;
        float panel = portrait ? w-2*edge : side;
        float artX = portrait ? (w-side)/2 : edge;
        float artY = portrait ? Math.max(dp(42),h*.06f) : h*(compact ? .05f : .082f);
        float bottom = portrait ? h-Math.max(dp(48),h*.067f) : h*(compact ? .95f : .911f);
        float volH = portrait ? dp(31) : (compact ? dp(21) : clamp(dp(24),h*.048f,dp(36)));
        float trH = portrait ? clamp(dp(47),h*.071f,dp(78)) : clamp(dp(33),h*.0775f,dp(66));
        float margin = portrait ? 0 : (compact ? dp(1) : clamp(dp(2),h*.017f,dp(14)));
        float trTop = bottom-volH-margin-trH;
        float seekH = portrait ? dp(37) : dp(compact ? 30 : 37);
        float seekY = trTop - margin - seekH;
        float capH = portrait ? Math.max(dp(42),Math.min(dp(59),w*.102f)) : clamp(dp(31),h*.0725f,dp(62));
        float capY = portrait ? artY+side+clamp(dp(13),h*.0245f,dp(34)) : seekY-capH;
        if (portrait && !showText) {
            artY = Math.max(artY,(seekY-capH-side)/2);
            capY = artY+side+dp(17);
        }
        place(art,artX,artY,side,side);
        float metaButton = portrait ? dp(36) : clamp(dp(26),w*.031f,dp(42));
        float titlePx = portrait ? clamp(dp(17),w*.046f,dp(27)) : clamp(dp(11),w*.0132f,dp(20));
        float artistPx = portrait ? clamp(dp(12),w*.0335f,dp(17)) : clamp(dp(10),w*.0116f,dp(17));
        float pairH = titlePx*1.35f+artistPx*1.3f;
        float textTop = capY+(capH-pairH)/2;
        font(title,titlePx); font(artist,artistPx);
        place(title,edge,textTop,panel-2*metaButton,titlePx*1.35f);
        place(artist,edge,textTop+titlePx*1.35f,panel-2*metaButton,artistPx*1.3f);
        control("favorite",edge+panel-2*metaButton,capY,metaButton,capH,dp(portrait ? 15 : 13));
        control("more",edge+panel-metaButton,capY,metaButton,capH,dp(portrait ? 16 : 13));
        float token = dp(portrait ? 26 : 21);
        tile("favorite",LIGHT,token/2,token); tile("more",LIGHT,token/2,token);
        float rangeH = seekH*.60f;
        place(progress,edge,seekY,panel,rangeH);
        float times = portrait ? dp(10) : clamp(dp(9),w*.0095f,dp(12));
        font(elapsed,times); font(duration,times); font(quality,times*.9f);
        place(elapsed,edge,seekY+rangeH,panel*.28f,seekH-rangeH);
        place(duration,edge+panel*.72f,seekY+rangeH,panel*.28f,seekH-rangeH);
        float mark = times*6.2f;
        place(quality,edge+(panel-mark)/2,seekY+rangeH+(seekH-rangeH-times*1.45f)/2,mark,times*1.45f);
        String[] transport = {"shuffle","previous","toggle","next","repeat"};
        transportSize = portrait ? dp(25) : clamp(dp(20),w*.026f,dp(28));
        for (int i=0;i<5;i++) {
            float cell = panel*.18f;
            float x = edge+(panel-cell)*i/4;
            float symbol = i == 2 ? (portrait ? dp(34) : clamp(dp(27),w*.032f,dp(36))) : transportSize;
            control(transport[i],x,trTop,cell,trH,symbol);
            buttons.get(transport[i]).setTint(INK);
        }
        modeTile = dp(23);
        float volumeButton = dp(portrait ? 24 : 21), gap = dp(5);
        control("mute",edge,bottom-volH,volumeButton,volH,dp(11));
        control("loud",edge+panel-volumeButton,bottom-volH,volumeButton,volH,dp(16));
        place(volume,edge+volumeButton+gap,bottom-volH,panel-2*(volumeButton+gap),volH);
        float clickH = portrait ? Math.max(dp(36),h*.05f) : clamp(dp(30),h*.07f,dp(52));
        control("handle",w/2-dp(43),0,dp(86),clickH,clamp(dp(31),w*.038f,dp(44)));

        float textX = portrait ? edge-dp(2) : .476f*w;
        float textY = portrait ? capY+capH+dp(8) : .1f*h;
        float textW = portrait ? w-2*textX : .446f*w;
        float textH = Math.max(dp(20),portrait ? seekY-textY-dp(5) : .82f*h);
        place(lyrics,textX,textY,textW,textH);
        anchor = textH*(portrait ? .20f : .345f);
        sizeSpacer(leading,anchor);
        sizeSpacer(trailing,textH-anchor);
        lineSize = (portrait ? clamp(dp(22),w*.058f,dp(36)) : clamp(dp(23),w*.0265f,dp(47))) * scale;
        lyricAdapter.notifyDataSetChanged();
        font(empty,clamp(dp(18),w*.023f,dp(27))); font(importButton,dp(13));
        place(empty,textX,textY+textH*.49f-dp(32),textW,dp(32));
        place(importButton,textX,textY+textH*.49f+dp(5),dp(111),dp(32));

        float railW = dp(34), railH = clamp(dp(26),h*.06f,dp(42));
        float railX = w-w*.004f-railW;
        float railY = h*.47f-railH*5*.32f;
        control("copy",railX,railY-railH,railW,railH,dp(15));
        control("translation",railX,railY,railW,railH,dp(15));
        control("later",railX,railY+railH,railW,railH,dp(15));
        font(offsetLabel,dp(10));
        place(offsetLabel,railX+(railW-dp(23))/2,railY+railH*2+(railH-dp(15))/2,dp(23),dp(15));
        control("earlier",railX,railY+railH*3,railW,railH,dp(15));
        float actionW = dp(39), actionH = dp(40);
        float actionX = portrait ? w-edge+dp(8) : w*.989f;
        float actionY = h-(portrait ? Math.max(dp(3),h*.01f) : h*.015f)-actionH;
        if (portrait) control("config",actionX-actionW*3,actionY,actionW,actionH,dp(16));
        else control("config",railX,railY+railH*4,railW,railH,dp(15));
        control("display",actionX-actionW*2,actionY,actionW,actionH,dp(19));
        control("queue",actionX-actionW,actionY,actionW,actionH,dp(19));
        updateVisibility();
        wasShuffle = null;
        previousRepeat = -1;
        tick();
        post(() -> center(false));
    }

    private void sizeSpacer(View view,float height) {
        int pixels = Math.max(1,px(height));
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (p == null) p = new AbsListView.LayoutParams(-1,pixels);
        p.width = -1;
        p.height = pixels;
        view.setLayoutParams(p);
    }

    private void updateVisibility() {
        boolean has = rows != null && rows.length() > 0;
        lyrics.setVisibility(showText && has ? VISIBLE : GONE);
        empty.setVisibility(showText && !has ? VISIBLE : GONE);
        importButton.setVisibility(showText && !has ? VISIBLE : GONE);
        boolean rail = showText && !portrait && has;
        for(String id : new String[]{"copy","translation","later","earlier"}) {
            buttons.get(id).setVisibility(rail ? VISIBLE : GONE);
        }
        offsetLabel.setVisibility(rail ? VISIBLE : GONE);
        buttons.get("config").setVisibility((portrait || rail) ? VISIBLE : GONE);
        tile("display",showText ? 0x3af8e1ee : 0,dp(6),dp(25));
    }
    private static String time(double seconds) {
        int n = Math.max(0,(int)seconds);
        return (n/60) + ":" + (n%60 < 10 ? "0" : "") + (n%60);
    }

    void tick() {
        if (getVisibility() != VISIBLE) return;
        double total = Math.max(0,ui.duration());
        double pos = dragging ? total * progress.getProgress() / 1000 : Math.max(0,ui.position());
        String now = time(pos), end = time(total);
        if (!now.equals(previousElapsed)) { elapsed.setText(now); previousElapsed = now; }
        if (!end.equals(previousDuration)) { duration.setText(end); previousDuration = end; }
        if (!dragging) progress.setProgress(total > 0 ? Math.min(1000,(int)(1000*pos/total)) : 0);
        if (!volume.isPressed()) volume.setProgress((int)Math.round(1000*ui.volume()));
        boolean playing = ui.playing(), favorite = ui.isFavorite(songId), shuffle = ui.shuffle();
        int repeat = ui.repeat();
        if (wasPlaying == null || wasPlaying != playing) {
            buttons.get("toggle").setSymbol(playing ? "pause" : "play");
            buttons.get("toggle").setContentDescription(playing ? "暂停" : "播放");
            wasPlaying = playing;
        }
        if (wasFavorite == null || wasFavorite != favorite) {
            buttons.get("favorite").setTint(favorite ? 0xffffcade : SECONDARY);
            buttons.get("favorite").setContentDescription(favorite ? "取消收藏" : "收藏歌曲");
            wasFavorite = favorite;
        }
        if (wasShuffle == null || wasShuffle != shuffle) { mode("shuffle",shuffle); wasShuffle=shuffle; }
        if (previousRepeat != repeat) {
            buttons.get("repeat").setSymbol(repeat == 2 ? "repeatOne" : "repeat");
            mode("repeat",repeat != 0); previousRepeat = repeat;
        }
        updateCurrent(pos);
    }
    private void mode(String key,boolean on) {
        tile(key,on ? INK : 0,dp(6),modeTile);
        LyricButton b = buttons.get(key);
        b.setTint(on ? 0xff725475 : SECONDARY);
        b.setIconSize(on ? dp(16) : transportSize);
    }
    private void updateCurrent(double position) {
        if (!showText || rows == null || rows.length() == 0) return;
        int lo = 0, hi = rows.length();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            JSONArray line = row(mid);
            if (line != null && line.optDouble(0,0) <= position-offset) lo = mid + 1;
            else hi = mid;
        }
        int next = Math.max(0,lo-1);
        boolean changed = next != active;
        if (changed) {
            active = next;
            for (int i=0; i<lyrics.getChildCount(); i++) {
                View v = lyrics.getChildAt(i);
                if (v instanceof LyricRow) ((LyricRow) v).highlight();
            }
        }
        boolean resume = browseUntil > 0 && SystemClock.uptimeMillis() >= browseUntil;
        if (resume) browseUntil = 0;
        if ((changed || resume) && browseUntil == 0) center(true);
    }
    private void center(boolean smooth) {
        if (active < 0 || !showText || lyrics.getHeight() == 0) return;
        if (smooth) lyrics.smoothScrollToPositionFromTop(active+1,px(anchor),280);
        else lyrics.setSelectionFromTop(active+1,px(anchor));
    }
    private String offsetText() {
        String number = offset == (int)offset ? Integer.toString((int)offset) : Float.toString(offset);
        return (offset > 0 ? "+" : "") + number + " s";
    }
    private void setOffset(float value) {
        offset = clamp(-30,value,30);
        prefs.edit().putFloat("offset."+songId,offset).apply();
        offsetLabel.setText(offsetText());
        tick();
    }
    private void setTranslation(boolean value) {
        translation = value;
        prefs.edit().putBoolean("translation",value).apply();
        lyricAdapter.notifyDataSetChanged();
        post(() -> center(false));
    }
    private void showSettings() {
        String[] choices = {
            "增大歌词字号", "减小歌词字号",
            translation ? "隐藏译文" : "显示译文", reading ? "隐藏罗马音" : "显示罗马音",
            "歌词延后 0.5 秒", "歌词提前 0.5 秒", "还原歌词时间（"+offsetText()+"）", "导入 LRC 歌词"
        };
        settings = new AlertDialog.Builder(ui.activity).setTitle("歌词设置")
            .setItems(choices,(dialog,which) -> {
                switch(which) {
                    case 0: case 1:
                        scale = clamp(.8f,scale + (which == 0 ? .1f : -.1f),1.35f);
                        prefs.edit().putFloat("scale",scale).apply();
                        layoutControls(); break;
                    case 2: setTranslation(!translation); break;
                    case 3:
                        reading = !reading;
                        prefs.edit().putBoolean("reading",reading).apply();
                        lyricAdapter.notifyDataSetChanged();
                        post(() -> center(false)); break;
                    case 4: setOffset(offset+.5f); break;
                    case 5: setOffset(offset-.5f); break;
                    case 6: setOffset(0); break;
                    case 7: ui.importLyrics(); break;
                }
            }).create();
        settings.setOnDismissListener(d -> settings = null);
        settings.show();
    }
    boolean back() {
        if (settings != null && settings.isShowing()) { settings.dismiss(); return true; }
        return false;
    }
    private void copy() {
        JSONArray line = row(active);
        if (line == null) return;
        ClipboardManager cb = (ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cb != null) {
            cb.setPrimaryClip(ClipData.newPlainText("歌词",line.optString(1)));
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(getContext(),"已复制当前歌词",Toast.LENGTH_SHORT).show();
        }
    }

    private final class LyricAdapter extends BaseAdapter {
        @Override public int getCount() { return rows == null ? 0 : rows.length(); }
        @Override public Object getItem(int pos) { return row(pos); }
        @Override public long getItemId(int pos) { return pos; }
        @Override public View getView(int pos,View convert,ViewGroup parent) {
            LyricRow r = convert instanceof LyricRow ? (LyricRow) convert : new LyricRow();
            r.bind(pos);
            return r;
        }
    }
    private final class LyricRow extends LinearLayout {
        private final TextView primary, tr, ro;
        private int index = -1;
        LyricRow() {
            super(NativeNowPlaying.this.getContext());
            setOrientation(VERTICAL);
            setLayoutParams(new AbsListView.LayoutParams(-1,-2));
            primary = label(true); tr = label(false); ro = label(false);
        }
        private TextView label(boolean main) {
            TextView t = new TextView(getContext());
            t.setIncludeFontPadding(false);
            t.setTextColor(main ? INK : SECONDARY);
            t.setTypeface(Typeface.create("sans-serif",main ? Typeface.BOLD : Typeface.NORMAL));
            addView(t,new LinearLayout.LayoutParams(-1,-2));
            return t;
        }
        void bind(int pos) {
            index = pos;
            JSONArray line = row(pos);
            if (line == null) return;
            float size = Math.max(dp(12),lineSize);
            setPadding(px(size*.09f),0,0,px(size*(portrait ? .67f : .85f)));
            primary.setText(line.optString(1)); font(primary,size);
            setSub(tr,line.optString(2),translation,size*.49f);
            setSub(ro,line.optString(3),reading,size*.49f);
            highlight();
        }
        private void setSub(TextView v,String value,boolean enabled,float size) {
            v.setVisibility(enabled && !value.isEmpty() ? VISIBLE : GONE);
            v.setText(value); font(v,size);
            v.setPadding(0,px(size*.25f),0,0);
        }
        void highlight() {
            boolean near = Math.abs(index-active) == 1, current = index == active;
            setAlpha(current ? 1 : (near ? .27f : .12f));
            if (Build.VERSION.SDK_INT >= 31) RowEffects.apply(this,current ? 0 : dp(1));
        }
    }
    private static final class RowEffects {
        static android.graphics.RenderEffect cached;
        static int radius;
        static void apply(View v,int amount) {
            if (amount > 0 && (cached == null || radius != amount)) {
                radius = amount;
                cached = android.graphics.RenderEffect.createBlurEffect(amount,amount,android.graphics.Shader.TileMode.CLAMP);
            }
            v.setRenderEffect(amount == 0 ? null : cached);
        }
    }
    private final class ThinSlider extends SeekBar {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ThinSlider(boolean loudness) {
            super(NativeNowPlaying.this.getContext());
            setMax(1000);
            setContentDescription(loudness ? "播放音量" : "播放进度");
            setPadding(0,0,0,0);
            setSplitTrack(false);
            setThumb(new ColorDrawable(Color.TRANSPARENT));
            setBackgroundColor(Color.TRANSPARENT);
            setProgressDrawable(new ColorDrawable(Color.TRANSPARENT));
            setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) { if (!loudness) dragging = true; }
                @Override public void onProgressChanged(SeekBar bar,int value,boolean user) {
                    invalidate();
                    if (!user) return;
                    if (loudness) ui.setVolume(value/1000d);
                    else if (dragging) {
                        elapsed.setText(time(ui.duration()*value/1000d)); previousElapsed = "";
                    } else ui.seek(ui.duration()*value/1000d);
                }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    if (!loudness) {
                        dragging = false;
                        ui.seek(ui.duration()*bar.getProgress()/1000d);
                        tick();
                    }
                }
            });
        }
        @Override protected synchronized void onDraw(Canvas c) {
            float width = getWidth(), y = getHeight()/2f, rad = Math.max(1,dp(5)/2f);
            paint.setColor(0x44f5dee8); c.drawRoundRect(0,y-rad,width,y+rad,rad,rad,paint);
            float end = width*getProgress()/getMax();
            if (end <= 0) return;
            paint.setColor(0xffecd2dc); c.drawRoundRect(0,y-rad,end,y+rad,rad,rad,paint);
            if (isPressed()) c.drawCircle(Math.min(width-rad,Math.max(rad,end)),y,rad*1.8f,paint);
        }
    }
}
