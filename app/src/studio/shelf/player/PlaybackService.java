package studio.shelf.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

public final class PlaybackService extends Service {
    private static final String CHANNEL="media";
    private static final int NOTIFICATION=51;
    private Playback engine;
    private boolean foreground;

    static PendingIntent openActivity(Context ctx){
        Intent open=new Intent(ctx,PlayerActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx,1,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private PendingIntent command(String action,int request){
        return PendingIntent.getService(this,request,new Intent(this,PlaybackService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    @Override public void onCreate(){
        super.onCreate();
        if(Build.VERSION.SDK_INT>=26) {
            NotificationChannel channel=new NotificationChannel(CHANNEL,"音乐播放",NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            channel.setSound(null,null);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        engine=Playback.get(this);
    }
    private Notification build(){
        Notification.Builder b=Build.VERSION.SDK_INT>=26 ? new Notification.Builder(this,CHANNEL) : new Notification.Builder(this);
        boolean playing=engine.active();
        return b.setSmallIcon(R.drawable.note).setContentTitle(engine.title()).setContentText(engine.artist())
                .setContentIntent(openActivity(this)).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT).setShowWhen(false).setOnlyAlertOnce(true)
                .setOngoing(playing)
                .addAction(new Notification.Action.Builder(R.drawable.prev,"上一首",command("prev",2)).build())
                .addAction(new Notification.Action.Builder(playing?R.drawable.pause:R.drawable.play,playing?"暂停":"播放",command("toggle",3)).build())
                .addAction(new Notification.Action.Builder(R.drawable.next,"下一首",command("next",4)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(engine.session.getSessionToken()).setShowActionsInCompactView(0,1,2))
                .build();
    }
    void promote(){
        if(!foreground){startForeground(NOTIFICATION,build()); foreground=true;}
    }
    void clearNotification() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        getSystemService(NotificationManager.class).cancel(NOTIFICATION);
        stopSelf();
    }
    void refresh(){
        if (engine.trackId().isEmpty()) { clearNotification(); return; }
        if(engine.active())promote();
        else if(foreground){stopForeground(STOP_FOREGROUND_DETACH); foreground=false;}
        if(!engine.trackId().isEmpty()) getSystemService(NotificationManager.class).notify(NOTIFICATION,build());
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(engine.service==null)engine.attached(this);
        String action=intent==null ? null : intent.getAction();
        if("prev".equals(action))engine.step(-1,false);
        else if("next".equals(action))engine.step(1,false);
        else if("toggle".equals(action))engine.setPlaying(!engine.active());
        if(engine.trackId().isEmpty()){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onTaskRemoved(Intent root){
        if(!engine.active()){
            stopForeground(STOP_FOREGROUND_REMOVE);
            getSystemService(NotificationManager.class).cancel(NOTIFICATION);
            stopSelf();
        }
        super.onTaskRemoved(root);
    }
    @Override public void onDestroy(){
        engine.detached(this);
        if (engine.service == null) getSystemService(NotificationManager.class).cancel(NOTIFICATION);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
