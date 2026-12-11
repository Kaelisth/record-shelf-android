package studio.shelf.player;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;

/** Native rendering of the album shelf and compact transport. */
final class NativeShelf extends FrameLayout {
    private final NativePlayer ui;
    private static final int BG = 0xff0b0b0d, PANEL = 0xff1c1c20, WHITE = 0xffefedf0, MUTED = 0xff8d8a91;
    private static final int INK = 0xff17161a;
    private static final String[] SORT_MODES = {"title","frequent","recent"};
    private static final String[] SORT_LABELS = {"标题 A-Z","常听音乐","最近添加"};
    private final Collator titles = Collator.getInstance(Locale.CHINA);
    private String selected = "shikai", category = "albums", detail = "", sort, search = "";
    private boolean reverse, portrait, stackedSort;
    private float w,h,rail,gutter,head,miniH,cardW,cardH;
    private int index;
    private final ArrayList<JSONObject> albums = new ArrayList<>();
    private Deck deck;
    private Ruler ruler;
    private MiniProgress progress;
    private Glyph toggle, currentAlbumToggle, shuffle, repeat, favorite;
    private TextView miniTitle, miniArtist;
    private ImageView miniArt,railArt;
    private String miniKey="";
    private boolean scheduled;
    private final Runnable resized = () -> { scheduled=false; render(); };

    NativeShelf(NativePlayer ui) {
        super(ui.getContext()); this.ui=ui; titles.setStrength(Collator.PRIMARY);
        setBackgroundColor(BG);
    }

    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        if (!scheduled) { scheduled=true; post(resized); }
    }

    private float d(float n) { return ui.dp(n); }
    private static float bound(float n,float min,float max) { return Math.max(min,Math.min(max,n)); }
    private static String s(JSONObject o,String k) { return o==null?"":o.optString(k,""); }
    private static int color(String hex,int fallback) {
        try {return Color.parseColor(hex);}catch(Exception ignored) {return fallback;}
    }
    private static GradientDrawable bg(int c,float radius) {
        GradientDrawable drawable=new GradientDrawable();drawable.setColor(c);drawable.setCornerRadius(radius);return drawable;
    }
    private static void rounded(View v,int c,float radius) {
        v.setBackground(bg(c,radius));v.setClipToOutline(true);
    }
    private static void put(FrameLayout parent,View v,float x,float y,float width,float height) {
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.max(1,Math.round(width)),Math.max(1,Math.round(height)));
        lp.leftMargin=Math.round(x);lp.topMargin=Math.round(y);lp.gravity=Gravity.TOP|Gravity.LEFT;parent.addView(v,lp);
    }
    private FrameLayout frame(FrameLayout parent,float x,float y,float width,float height) {
        FrameLayout f=new FrameLayout(getContext());put(parent,f,x,y,width,height);return f;
    }
    private static void action(View v,String label,Runnable tap) {
        v.setContentDescription(label);v.setFocusable(true);v.setOnClickListener(view->tap.run());
    }
    private TextView text(FrameLayout parent,String value,float size,int c,boolean bold,float x,float y,float width,float height) {
        TextView t=new TextView(getContext());t.setText(value);t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);t.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);
        t.setTextColor(c);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        put(parent,t,x,y,width,height);return t;
    }
    private ImageView art(FrameLayout parent,String url,float x,float y,float size,float radius) {
        ImageView img=new ImageView(getContext());img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rounded(img,0xff302f33,radius);put(parent,img,x,y,size,size);if(!url.isEmpty())ui.art(img,url);return img;
    }
    private Glyph icon(FrameLayout parent,String symbol,int tint,float size,float x,float y,float width,float height,String label,Runnable tap) {
        Glyph g=new Glyph(symbol,tint,size);put(parent,g,x,y,width,height);
        if(tap!=null)action(g,label,tap);return g;
    }

    void render() {
        if(getWidth()<2||getHeight()<2)return;
        w=getWidth();h=getHeight();portrait=w<h;
        gutter=portrait?bound(w*.04f,d(12),d(28)):bound(w*.0265f,d(14),d(36));
        rail=portrait?0:bound(w*.049f,d(35),d(70));
        head=portrait?Math.min(h*.19f,d(108)):bound(h*.114f,d(36),d(74));
        miniH=portrait?bound(h*.1f,d(60),d(82)):bound(h*.10f,d(42),d(66));
        albums.clear();
        for(int i=0;i<ui.albums.length();i++){JSONObject a=ui.albums.optJSONObject(i);if(a!=null)albums.add(a);}
        sort=ui.albumSort();
        reverse=ui.reversed();
        albums.sort(this::compareAlbums);
        if(reverse)Collections.reverse(albums);
        float tabWidth=Math.max(d(48),bound(w*.0149f,d(12),d(18))*4.15f);
        float sortWidth=3*bound(w*.0095f,d(8),d(12))*5.5f + bound(w*.03f,d(26),d(35));
        stackedSort=!portrait && "albums".equals(category) && rail+2*gutter+4*tabWidth+sortWidth+d(8)>w;
        if(stackedSort)head+=d(32);
        index=0;
        for(int i=0;i<albums.size();i++)if(selected.equals(s(albums.get(i),"id"))){index=i;break;}
        if(!albums.isEmpty())selected=s(albums.get(index),"id");
        removeAllViews();deck=null;ruler=null;railArt=null;currentAlbumToggle=null;toggle=null;progress=null;
        header();
        if(!portrait)side();
        if(ui.tracks.length()==0) {
            emptyLibrary();
            return;
        }
        if(category.equals("albums")) shelf(); else list();
        mini();tick();
    }

    private int compareAlbums(JSONObject a, JSONObject b) {
        int order = 0;
        if ("frequent".equals(sort)) order = Long.compare(b.optLong("playCount"), a.optLong("playCount"));
        if (order == 0 && !"title".equals(sort)) order = Long.compare(b.optLong("addedAt"), a.optLong("addedAt"));
        if (order == 0) order = titles.compare(s(a,"title"), s(b,"title"));
        return order != 0 ? order : s(a,"id").compareTo(s(b,"id"));
    }

    private void changeSort(String mode, boolean reversed) {
        selected = "";
        ui.setAlbumSort(mode,reversed);
        render();
    }

    private void emptyLibrary() {
        float centerX = (rail+w)/2, centerY = (head+h)/2;
        TextView label = text(this,"暂无音乐",d(17),MUTED,true,rail,centerY-d(46),w-rail,d(30));
        label.setGravity(Gravity.CENTER);
        TextView add = text(this,"导入本地音乐",d(13),WHITE,true,centerX-d(60),centerY,d(120),d(44));
        add.setGravity(Gravity.CENTER);
        rounded(add,PANEL,d(13));
        action(add,"导入本地音乐",ui::importAudio);
    }

    private void change(String tab) {category=tab;detail="";search="";render();}
    private void header() {
        float left=rail+gutter;
        float top=portrait?bound(h*.021f,d(9),d(20)):bound(h*.045f,d(1),d(28));
        float rowH=portrait?d(45):Math.min(d(42),head-top+d(4));
        if(portrait) {
            Glyph logo=icon(this,"logo",WHITE,d(28),left,top,d(34),rowH,"音乐库菜单",null);
            action(logo,"音乐库菜单",()->menu(logo,true));left+=d(43);
        }
        String[] keys={"songs","albums","lists","artists"};
        String[] labels={"歌曲","专辑","歌单","艺人"};
        int[] counts={ui.tracks.length(),ui.albums.length(),ui.tracks.length()==0?0:2,artists().size()};
        float font=portrait?bound(w*.0365f,d(12),d(18)):bound(w*.0149f,d(12),d(18));
        float available=w-left-gutter;
        float tabW=portrait?Math.min(available/4,d(92)):Math.max(d(48),font*4.15f);
        for(int i=0;i<keys.length;i++) {
            FrameLayout tab=frame(this,left+i*tabW,top,tabW,rowH);
            int tint=category.equals(keys[i])?WHITE:0xff747277;
            text(tab,labels[i],font,tint,true,0,0,2.2f*font,rowH);
            text(tab,String.valueOf(counts[i]),font*.64f,tint,true,2.17f*font,0,tabW-2.17f*font,rowH);
            final String key=keys[i];action(tab,labels[i],()->change(key));
        }
        if(!category.equals("albums"))return;
        float button=bound(portrait?d(31):w*.03f,d(26),d(35));
        float sortY=portrait?(head-d(37)):(stackedSort?head-button-d(2):top+(rowH-button)/2);
        float mx=w-gutter-button;
        Glyph menu=icon(this,"sliders",WHITE,button*.50f,mx,sortY,button,button,"音乐库选项",null);rounded(menu,PANEL,button);
        action(menu,"音乐库选项",()->menu(menu,false));
        float small=portrait?d(10):bound(w*.0095f,d(8),d(12));
        float sw=small*5.5f;
        for(int i=0;i<SORT_MODES.length;i++) {
            String mode=SORT_MODES[i];boolean active=mode.equals(sort);
            float tx=mx-(SORT_MODES.length-i)*sw-d(4);
            FrameLayout btn=frame(this,tx,sortY-d(2),sw,button+d(4));
            TextView txt=text(btn,SORT_LABELS[i],small,active?WHITE:MUTED,true,0,0,sw,button+d(4));
            txt.setGravity(Gravity.CENTER);btn.setSelected(active);action(btn,txt.getText().toString(),()->changeSort(mode,false));
            if(active)line(btn,sw*.15f,button-d(1),sw*.70f,Math.max(1,d(1)),WHITE);
        }
    }
    private void line(FrameLayout parent,float x,float y,float width,float height,int color) {
        View l=new View(getContext());l.setBackgroundColor(color);put(parent,l,x,y,width,height);
    }
    private void side() {
        float sy=bound(h*.09f,d(6),d(55));
        Glyph logo=icon(this,"logo",WHITE,rail*.58f,0,sy,rail,rail*.85f,"音乐库菜单",null);
        action(logo,"音乐库菜单",()->menu(logo,true));
        float b=rail*.68f,x=(rail-b)/2;
        float y=sy+rail*1.18f;
        icon(this,"home",MUTED,b*.54f,x,y,b,b,"返回专辑架",()->{selected="shikai";change("albums");});
        icon(this,"compass",MUTED,b*.54f,x,y+b*1.2f,b,b,"搜索音乐",this::searchDialog);
        Glyph lib=icon(this,"library",0xffc4c2c8,b*.54f,x,y+b*2.4f,b,b,"所有歌曲",()->change("songs"));rounded(lib,PANEL,b*.28f);
        Glyph options=icon(this,"settings",MUTED,b*.5f,x,h-miniH-b,b,b,"音乐库选项",null);
        action(options,"音乐库选项",()->menu(options,false));
        float av=rail*.58f;
        if(ui.tracks.length()>0) {
            railArt=art(this,s(ui.track(),"cover"),(rail-av)/2,h-miniH/2-av/2,av,av);
            action(railArt,"打开播放页",ui::showPlayer);
        }
    }

    private void shelf() {
        if(albums.isEmpty())return;
        float area=h-miniH-head;
        float rh=portrait?bound(area*.12f,d(44),d(64)):bound(area*.13f,d(31),d(58));
        cardW=Math.max(d(42),Math.min(Math.min((w-rail)*(portrait?.635f:.297f),d(405)),(area-rh-d(12))/1.306f));
        cardH=cardW*1.306f;
        float y=head+(area-rh-cardH)/2;
        deck=new Deck(getContext());put(this,deck,rail,y,w-rail,cardH);
        buildBooks();
        ruler=new Ruler();put(this,ruler,rail+gutter,y+cardH,w-rail-gutter*2,rh);
    }
    private static float thickness(String id) {
        switch(id) {
            case "pink":case "thorn":return .108f;case "aimer":return .110f;
            case "omokage":return .112f;case "psycho":return .115f;case "dark":return .116f;
            case "bonds":return .147f;case "green":return .149f;default:return .127f;
        }
    }
    private int spineInk(String id,int paper) {
        switch(id) {
            case "pink":case "thorn":case "omokage":case "psycho":case "dark":case "band":return 0xfffff9f7;
            default:return Color.luminance(paper)>.23?INK:0xfffff9f7;
        }
    }
    private float spineW(JSONObject a) {return Math.max(d(15),cardW*thickness(s(a,"id")));}
    private void buildBooks() {
        deck.removeAllViews();currentAlbumToggle=null;
        float gap=Math.max(d(3),cardW*.016f);
        float left=(w-rail-cardW)/2;
        int start=index;
        while(start>0&&left>-cardW){start--;left-=spineW(albums.get(start))+gap;}
        for(int i=start;i<albums.size()&&left<w-rail;i++){
            JSONObject a=albums.get(i);String id=s(a,"id");boolean open=i==index;
            float cw=open?cardW:spineW(a),ch=open?cardH:cardH*.933f;
            int paper=color(s(a,"color"),0xffcbbdb4),ink=spineInk(id,paper);
            FrameLayout book=frame(deck,left,cardH-ch,cw,ch);rounded(book,paper,cw*(open?.045f:.13f));
            if(open) face(book,a,paper);else {
                final int target=i;action(book,"选择专辑 "+s(a,"title"),()->select(target));
                float titleH=Math.max(d(11),cardW*.052f);
                float titleW=ch-cw-cardW*.08f;
                TextView label=text(book,"",Math.max(d(9),cardW*.0365f),ink,true,(cw+titleH)/2,cardW*.046f,titleW,titleH);
                android.text.SpannableStringBuilder tb=new android.text.SpannableStringBuilder(s(a,"title")+"   ");
                int split=tb.length();tb.append(s(a,"artist"));
                tb.setSpan(new android.text.style.RelativeSizeSpan(.67f),split,tb.length(),0);
                tb.setSpan(new android.text.style.ForegroundColorSpan((ink&0xffffff)|0xb0000000),split,tb.length(),0);
                label.setText(tb);label.setPivotX(0);label.setPivotY(0);label.setRotation(90);
                art(book,s(a,"cover"),cw*.08f,ch-cw*.93f,cw*.85f,cw*.065f);
            }
            left+=cw+gap;
        }
    }
    private void face(FrameLayout book,JSONObject a,int paper) {
        String id=s(a,"id");
        int ink=Color.luminance(paper)>.23?INK:WHITE;
        float p=cardW*.048f, cover=cardW-2*p, titleY=p+cover+cardW*.027f;
        ImageView coverView=art(book,s(a,"cover"),p,p,cover,cardW*.019f);
        action(coverView,"查看专辑 "+s(a,"title"),()->ui.albumMenu(id));
        TextView name=text(book,s(a,"title"),cardW*.071f,ink,true,p,titleY,cover,cardW*.097f);
        action(name,s(a,"title"),()->ui.albumMenu(id));
        text(book,s(a,"artist")+"   "+s(a,"year"),Math.max(d(7.5f),cardW*.036f),(ink&0xffffff)|0xb0000000,false,p,titleY+.100f*cardW,cover,cardW*.047f);
        float ah=cardW*.112f, aw=ah*1.24f,ay=cardH-ah-cardW*.019f;
        currentAlbumToggle=icon(book,"play",INK,ah*.48f,p,ay,aw,ah,"播放专辑",()->playAlbum(a));
        rounded(currentAlbumToggle,0xbfffffff,ah);
        float more=ah*.81f;Glyph options=icon(book,"more",ink,more*.54f,p+aw+cardW*.027f,ay+(ah-more)/2,more,more,"专辑曲目",()->ui.albumMenu(id));
        rounded(options,0x17000000,ah);
    }
    private void playAlbum(JSONObject a) {
        JSONArray tracks=a.optJSONArray("tracks");if(tracks==null||tracks.length()==0)return;
        if(s(a,"id").equals(s(ui.track(),"albumId")))ui.toggle();else ui.play(tracks.optString(0));tick();
    }
    private void select(int next) {
        next=Math.min(albums.size()-1,Math.max(0,next));if(next<0||next==index)return;
        index=next;selected=s(albums.get(index),"id");buildBooks();if(ruler!=null)ruler.invalidate();tick();
    }
    private final class Deck extends FrameLayout {
        float downX,downY;boolean dragging;
        Deck(Context context){super(context);setClipToPadding(true);}
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();dragging=false;}
            if(e.getActionMasked()==MotionEvent.ACTION_MOVE && Math.abs(e.getX()-downX)>d(9)&&Math.abs(e.getX()-downX)>Math.abs(e.getY()-downY)){dragging=true;return true;}
            return false;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();}
            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                float delta=downX-e.getX();
                if(Math.abs(delta)>d(21))select(index+(delta>0?1:-1)*Math.max(1,(int)(Math.abs(delta)/Math.max(d(59),cardW*.34f))));
            }
            return true;
        }
    }

    private final class Ruler extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Ruler(){super(NativeShelf.this.getContext());setContentDescription("时间轴，滑动浏览专辑");}
        @Override protected void onDraw(Canvas c) {
            int width=getWidth(),n=albums.size();if(n==0)return;
            float unit=Math.min(d(1),getHeight()/38f);
            float start=getHeight()-37*unit, base=start+19.5f*unit;
            float current=2*unit+index*(width-4*unit)/Math.max(1,n-1);
            int bars=Math.max(2,(int)(width/(6.5f*unit)));
            p.setStrokeCap(Paint.Cap.ROUND);
            for(int i=0;i<=bars;i++){
                float x=2*unit+(width-4*unit)*i/bars;
                double dx=(x-current)/(20*unit),blend=Math.exp(-dx*dx*.5);
                p.setColor(Color.argb((int)(57+blend*124),237,235,239));
                p.setStrokeWidth((i%5==0?1.6f:1.2f)*unit);
                c.drawLine(x,base,x,base-(float)((i%5==0?4:2.7)+8.5*blend)*unit,p);
            }
            p.setColor(0xffbbb9bd);Path tri=new Path();tri.moveTo(current-3*unit,start);tri.lineTo(current+3*unit,start);tri.lineTo(current,start+4*unit);tri.close();c.drawPath(tri,p);
            p.setTextSize(8*unit);p.setTypeface(Typeface.DEFAULT_BOLD);float last=-100*unit;String prev="";
            for(int i=0;i<n;i++) {
                JSONObject a=albums.get(i);String value=sort.equals("title")?s(a,"title"):s(a,"year");
                if(sort.equals("title")&&!value.isEmpty())value=value.substring(0,1);
                if(!sort.equals("title") && a.optInt("year")==0)continue;
                float x=Math.min(width-24*unit,2*unit+i*(width-4*unit)/Math.max(1,n-1));
                if(!value.equals(prev)&&x-last>38*unit){p.setColor(i==0||i==index?0xffcac7ce:0xff747177);c.drawText(value,x,start+33*unit,p);last=x;}
                prev=value;
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(e.getActionMasked()!=MotionEvent.ACTION_CANCEL)select(Math.round((e.getX()/Math.max(1,getWidth()))*(albums.size()-1)));return true;
        }
    }

    private void mini() {
        shuffle=repeat=favorite=null;miniKey="";
        float bh=portrait?Math.min(d(58),miniH-d(12)):bound(h*.079f,d(34),d(50));
        float y=h-miniH/2-bh/2;
        if(portrait) {
            float x=d(13), bw=w-2*x;
            FrameLayout bar=frame(this,x,y,bw,bh);rounded(bar,PANEL,d(13));
            float cover=bh*.72f;
            miniArt=art(bar,"",bh*.14f,(bh-cover)/2,cover,bh*.13f);
            float ix=bh*.14f+cover+d(7), btn=bound(bw*.095f,d(29),d(40)), controls=bw-3*btn-d(6);
            miniTitle=text(bar,"",d(12),WHITE,true,ix,bh*.12f,controls-ix-d(7),bh*.4f);
            miniArtist=text(bar,"",d(10),MUTED,false,ix,bh*.50f,controls-ix-d(7),bh*.31f);
            FrameLayout open=frame(bar,0,0,controls,bh);action(open,"展开正在播放",ui::showPlayer);
            toggle=icon(bar,"play",WHITE,d(16),controls,0,btn,bh,"播放",ui::toggle);
            icon(bar,"next",WHITE,d(16),controls+btn,0,btn,bh,"下一首",()->ui.skip(1));
            icon(bar,"queue",MUTED,d(17),controls+btn*2,0,btn,bh,"播放队列",ui::queue);
            progress=new MiniProgress(false);put(bar,progress,d(10),bh-d(4),bw-d(20),d(3));
        } else {
            float areaW=Math.min(w-rail-2*gutter,Math.min(d(820),w*.707f));
            float x=(w+rail-areaW)/2, gap=areaW*.007f, btn=areaW*.053f;
            float infoW=areaW*.266f, timeW=areaW*.305f, transportW=areaW-4*btn-6*gap-infoW-timeW;
            FrameLayout info=frame(this,x,y,infoW,bh);rounded(info,PANEL,bh*.29f);
            float cover=bh*.75f, ix=bh*.11f+cover+d(5);
            miniArt=art(info,"",bh*.11f,(bh-cover)/2,cover,bh*.15f);
            float favW=Math.min(d(26),infoW*.16f),tw=infoW-ix-favW;
            miniTitle=text(info,"",bound(w*.0108f,d(9),d(13)),WHITE,true,ix,bh*.13f,tw,bh*.37f);
            miniArtist=text(info,"",bound(w*.0086f,d(7.4f),d(11)),MUTED,false,ix,bh*.52f,tw,bh*.30f);
            action(info,"展开正在播放",ui::showPlayer);
            favorite=icon(info,"heart",MUTED,bh*.30f,infoW-favW,0,favW,bh,"收藏",ui::toggleFavorite);
            x+=infoW+gap;progress=new MiniProgress(true);put(this,progress,x,y,timeW,bh);rounded(progress,PANEL,bh*.29f);
            x+=timeW+gap;shuffle=icon(this,"shuffle",MUTED,bh*.37f,x,y,btn,bh,"随机播放",ui::toggleShuffle);rounded(shuffle,PANEL,bh*.27f);
            x+=btn+gap;FrameLayout transport=frame(this,x,y,transportW,bh);rounded(transport,PANEL,bh*.27f);
            float each=transportW/3;
            icon(transport,"prev",WHITE,bh*.35f,0,0,each,bh,"上一首",()->ui.skip(-1));
            toggle=icon(transport,"play",WHITE,bh*.36f,each,0,each,bh,"播放",ui::toggle);
            icon(transport,"next",WHITE,bh*.35f,2*each,0,each,bh,"下一首",()->ui.skip(1));
            x+=transportW+gap;repeat=icon(this,"repeat",MUTED,bh*.38f,x,y,btn,bh,"循环方式",ui::cycleRepeat);rounded(repeat,PANEL,bh*.27f);
            x+=btn+gap;Glyph vol=icon(this,"volume",MUTED,bh*.39f,x,y,btn,bh,"音量",ui::volumeMenu);rounded(vol,PANEL,bh*.27f);
            x+=btn+gap;Glyph q=icon(this,"queue",MUTED,bh*.39f,x,y,btn,bh,"播放队列",ui::queue);rounded(q,PANEL,bh*.27f);
        }
    }
    void playCountsChanged() {
        if ("albums".equals(category) && "frequent".equals(sort)) render();
        else tick();
    }

    void tick() {
        if(toggle==null)return;
        JSONObject track=ui.track();String id=s(track,"id"),key=id+"|"+s(track,"cover")+"|"+s(track,"title")+"|"+s(track,"artist");
        if(!key.equals(miniKey)){
            miniKey=key;miniTitle.setText(s(track,"title"));miniArtist.setText(s(track,"artist"));
            String src=s(track,"cover");if(!src.isEmpty()){ui.art(miniArt,src);if(railArt!=null)ui.art(railArt,src);}
        }
        boolean playing=ui.playing();
        toggle.setSymbol(playing?"pause":"play");toggle.setContentDescription(playing?"暂停":"播放");
        if(currentAlbumToggle!=null) {
            boolean on=playing&&selected.equals(s(track,"albumId"));
            currentAlbumToggle.setSymbol(on?"pause":"play");currentAlbumToggle.setContentDescription(on?"暂停":"播放专辑");
        }
        if(shuffle!=null)shuffle.setTint(ui.shuffle()?0xffc6a4da:MUTED);
        if(repeat!=null){repeat.setTint(ui.repeat()!=0?0xffc6a4da:MUTED);repeat.setSymbol(ui.repeat()==2?"repeat1":"repeat");}
        if(favorite!=null)favorite.setTint(ui.isFavorite(id)?0xffdc678e:MUTED);
        if(progress!=null)progress.invalidate();
    }
    private final class MiniProgress extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final boolean label;
        MiniProgress(boolean label){super(NativeShelf.this.getContext());this.label=label;if(label)setContentDescription("播放进度");}
        @Override protected void onDraw(Canvas c) {
            int width=getWidth(),height=getHeight();double sec=ui.position(),end=ui.duration();
            float amount=end<=0?0:bound((float)(sec/end),0,1);
            if(!label){p.setColor(0x24202028);c.drawRect(0,height-d(1),width,height,p);p.setColor(0xffb2afb4);c.drawRect(0,height-d(1),width*amount,height,p);return;}
            p.setColor(0xff38383c);c.drawRect(0,0,width*amount,height,p);
            p.setTextSize(bound(w*.009f,d(8),d(11)));p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(0xffc6c4cb);
            float ty=(height-p.descent()-p.ascent())/2;String max=ui.time(end);
            c.drawText(ui.time(sec),height*.22f,ty,p);c.drawText(max,width-p.measureText(max)-height*.22f,ty,p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(!label)return false;
            if(e.getActionMasked()==MotionEvent.ACTION_UP){ui.seek(bound(e.getX()/Math.max(1,getWidth()),0,1)*ui.duration());invalidate();}
            return true;
        }
    }
    private LinkedHashSet<String> artists() {
        LinkedHashSet<String> out=new LinkedHashSet<>();for(JSONObject a:albums)out.add(s(a,"artist"));return out;
    }
    private void menu(View anchor, boolean logo) {
        PopupMenu pop = new PopupMenu(getContext(),anchor);
        pop.getMenu().add(0,0,0,"导入本地音乐");
        if(ui.tracks.length()>0) {
            pop.getMenu().add(0,1,1,"搜索音乐");
            pop.getMenu().add(0,2,2,"播放队列");
            if("albums".equals(category))pop.getMenu().add(0,3,3,reverse?"恢复默认顺序":"反向排列");
        }
        if(logo && ui.hasSamples())pop.getMenu().add(0,4,4,"删除全部示例音乐");
        pop.setOnMenuItemClickListener(item->{switch(item.getItemId()){
            case 0:ui.importAudio();break;
            case 1:searchDialog();break;
            case 2:ui.queue();break;
            case 3:changeSort(sort,!reverse);break;
            case 4:ui.removeSamples();break;
        }return true;});
        pop.show();
    }
    private void searchDialog() {
        EditText box=new EditText(getContext());box.setSingleLine(true);box.setText(search);box.setHint("歌曲、专辑或艺人");
        LinearLayout pad=new LinearLayout(getContext());pad.setPadding(ui.dp(20),ui.dp(2),ui.dp(20),0);pad.addView(box,new LinearLayout.LayoutParams(-1,-2));
        new AlertDialog.Builder(ui.activity).setTitle("搜索音乐").setView(pad).setNegativeButton("取消",null).setPositiveButton("搜索",(dialog,b)->{
            category="songs";detail="";search=box.getText().toString().trim();render();
        }).show();
    }
    private void list() {
        float y=portrait?head-d(31):head;
        ScrollView sc=new ScrollView(getContext());sc.setVerticalScrollBarEnabled(false);put(this,sc,rail+gutter,y,w-rail-2*gutter,h-miniH-y);
        LinearLayout rows=new LinearLayout(getContext());rows.setOrientation(LinearLayout.VERTICAL);sc.addView(rows);
        if(!detail.isEmpty()||!search.isEmpty())row(rows,"",!search.isEmpty()?"搜索 · "+search:category.equals("artists")?detail:"我喜欢的音乐","", "back",()->{detail="";search="";render();});
        if(category.equals("artists")&&detail.isEmpty()) {
            for(String name:artists()) {
                int count=0;String cover="";
                for(JSONObject a:albums)if(s(a,"artist").equals(name)){if(count++==0)cover=s(a,"cover");}
                row(rows,cover,name,count+" 张专辑","arrow",()->{detail=name;render();});
            }
            return;
        }
        if(category.equals("lists")&&detail.isEmpty()) {
            int count=0;for(int i=0;i<ui.tracks.length();i++)if(ui.isFavorite(s(ui.tracks.optJSONObject(i),"id")))count++;
            row(rows,"","我喜欢的音乐",count+" 首歌曲","heart",()->{detail="favorites";render();});
            row(rows,"","播放队列","","queue",ui::queue);return;
        }
        String query=search.toLowerCase(Locale.ROOT);int visible=0;
        for(int i=0;i<ui.tracks.length();i++) {
            JSONObject t=ui.tracks.optJSONObject(i);String id=s(t,"id"),albumId=s(t,"albumId");
            JSONObject a=ui.album(albumId);
            if(category.equals("artists")&&!detail.equals(s(t,"artist"))&&!detail.equals(s(a,"artist")))continue;
            if(category.equals("lists")&&!ui.isFavorite(id))continue;
            if(!query.isEmpty()&&!(s(t,"title")+" "+s(t,"artist")+" "+s(a,"title")).toLowerCase(Locale.ROOT).contains(query))continue;
            row(rows,s(t,"cover"),s(t,"title"),s(t,"artist"),"play",()->{ui.play(id);ui.showPlayer();});visible++;
        }
        if(visible==0) {
            TextView empty=new TextView(getContext());empty.setGravity(Gravity.CENTER);empty.setTextSize(13);empty.setTextColor(MUTED);
            empty.setText(category.equals("lists")?"还没有收藏的歌曲":"没有找到匹配的音乐");rows.addView(empty,new LinearLayout.LayoutParams(-1,ui.dp(72)));
        }
    }
    private void row(LinearLayout rows,String src,String label,String meta,String sym,Runnable tap) {
        float rw=w-rail-2*gutter,rh=d(59),size=d(41);
        FrameLayout f=new FrameLayout(getContext());rows.addView(f,new LinearLayout.LayoutParams(-1,(int)rh));action(f,label,tap);
        if(!src.isEmpty())art(f,src,0,(rh-size)/2,size,category.equals("artists")&&detail.isEmpty()?size:d(5));
        else {Glyph lead=icon(f,sym,MUTED,d(19),0,(rh-size)/2,size,size,"",null);rounded(lead,PANEL,d(6));}
        float tx=size+d(11),tw=rw-tx-d(26);
        text(f,label,d(14),WHITE,true,tx,meta.isEmpty()?0:d(7),tw,meta.isEmpty()?rh:d(24));
        if(!meta.isEmpty())text(f,meta,d(11),MUTED,false,tx,d(31),tw,d(18));
        icon(f,src.isEmpty()?"arrow":sym,MUTED,d(14),rw-d(24),0,d(24),rh,"",null);
        line(f,0,rh-1,rw,1,0x14ffffff);
    }
    boolean back() {
        if(!detail.isEmpty()||!search.isEmpty()){detail="";search="";render();return true;}
        if(!category.equals("albums")){change("albums");return true;}return false;
    }

    private final class Glyph extends View {
        String symbol;int tint;final float size;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(String symbol,int tint,float size){super(NativeShelf.this.getContext());this.symbol=symbol;this.tint=tint;this.size=size;}
        void setSymbol(String value){if(!value.equals(symbol)){symbol=value;invalidate();}}
        void setTint(int value){if(value!=tint){tint=value;invalidate();}}
        private void path(Canvas c,boolean close,float... points){
            Path path=new Path();path.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);
            if(close)path.close();c.drawPath(path,p);
        }
        private void fill(){p.setStyle(Paint.Style.FILL);}
        private void stroke(){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override protected void onDraw(Canvas c) {
            float dim=Math.min(size,Math.min(getWidth(),getHeight()));c.save();c.translate((getWidth()-dim)/2,(getHeight()-dim)/2);c.scale(dim/24,dim/24);
            p.setColor(tint);stroke();
            switch(symbol) {
                case "logo": {
                    fill();c.drawRoundRect(0,0,24,24,6.7f,6.7f,p);p.setColor(BG);
                    Path cut=new Path();cut.moveTo(5,5.8f);cut.quadTo(8.3f,7,12,10.4f);cut.quadTo(16,6.8f,19,5.8f);cut.lineTo(19,15.4f);cut.quadTo(19,19.7f,12,19.7f);cut.quadTo(5,19.7f,5,15.4f);cut.close();c.drawPath(cut,p);break;}
                case "home":path(c,true,3,10,12,3,21,10,21,20,3,20);path(c,false,9,20,9,14,15,14,15,20);break;
                case "compass":c.drawCircle(12,12,9,p);path(c,true,16,8,13.5f,13.5f,8,16,10.5f,10.5f);break;
                case "library":path(c,false,4,4,4,20);path(c,false,9,4,9,20);path(c,false,14,4,19.5f,20);break;
                case "settings":path(c,true,8,3.7f,16,3.7f,21,11,17,19,8,20,3,12);c.drawCircle(12,12,2.5f,p);break;
                case "sliders":for(int i=0;i<3;i++){float x=5+i*7;path(c,false,x,3,x,21);fill();c.drawRoundRect(x-2,6+(i%2)*6,x+2,11+(i%2)*6,1,1,p);stroke();}break;
                case "more": fill();for(int x=5;x<21;x+=7)c.drawCircle(x,12,1.4f,p);break;
                case "play":fill();path(c,true,6,3,21,12,6,21);break;
                case "pause":fill();c.drawRoundRect(5,3,10,21,1,1,p);c.drawRoundRect(14,3,19,21,1,1,p);break;
                case "prev":case "next":
                    if(symbol.equals("prev")){c.translate(24,0);c.scale(-1,1);}fill();path(c,true,2,5,13,12,2,19);path(c,true,12,5,23,12,12,19);break;
                case "heart":{fill();Path heart=new Path();heart.moveTo(12,21);heart.cubicTo(8,18,2,13,2,8);heart.cubicTo(2,2,9,1,12,6);heart.cubicTo(15,1,22,2,22,8);heart.cubicTo(22,13,16,18,12,21);c.drawPath(heart,p);break;}
                case "queue":path(c,false,3,6,21,6);path(c,false,3,11,20,11);path(c,false,3,16,13,16);fill();path(c,true,16,14,21,17,16,20);break;
                case "shuffle":path(c,false,2,6,6,6,16,18,21,18);path(c,false,2,18,6,18,10,13);path(c,false,13,9,16,6,21,6);path(c,false,18,3,21,6,18,9);path(c,false,18,15,21,18,18,21);break;
                case "repeat":case "repeat1":path(c,false,3,12,3,9,6,6,21,6,18,3);path(c,false,21,6,18,9);path(c,false,21,12,21,15,18,18,3,18,6,21);path(c,false,3,18,6,15);if(symbol.equals("repeat1")){fill();p.setTextSize(9);c.drawText("1",10,15,p);}break;
                case "volume":path(c,true,2,9,6,9,11,5,11,19,6,15,2,15);c.drawArc(7,7,18,17,-53,106,false,p);c.drawArc(6,3,23,21,-50,100,false,p);break;
                case "back":path(c,false,15,5,8,12,15,19);break;
                case "arrow":path(c,false,9,5,16,12,9,19);break;
            }
            c.restore();
        }
    }
}
