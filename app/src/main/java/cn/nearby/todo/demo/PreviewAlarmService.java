package cn.nearby.todo.demo;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Only started by the visible preview button; real arrivals reuse TrackingService. */
public final class PreviewAlarmService extends Service {
    static volatile boolean running;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(!Notifications.allowed(this)){stopSelf();return START_NOT_STICKY;}
        if(Build.VERSION.SDK_INT>=29)startForeground(2,Notifications.previewNotification(this),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(2,Notifications.previewNotification(this));
        running=true;AlarmSession.begin(this,"",0,"提醒效果测试",true,()->stopSelf(startId));return START_NOT_STICKY;
    }
    @Override public void onDestroy(){running=false;AlarmSession.stopHost(this);stopForeground(true);super.onDestroy();}
}
