package cn.nearby.todo.demo;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.location.*;
import android.os.*;
import android.util.Log;
import java.util.*;
import static cn.nearby.todo.demo.RuleEngine.*;

public class TrackingService extends Service {
    static volatile boolean running;
    private static volatile TrackingService instance;
    private final Handler main=new Handler(Looper.getMainLooper());
    private LocationManager manager;
    private Source gps,network;
    private long startedElapsed,lastGpsElapsed;
    private String lastRejection="";private boolean receivedFix;
    private volatile boolean destroyed;
    private PowerManager.WakeLock trackingWake;
    private final Runnable tick=new Runnable(){public void run(){if(destroyed)return;AppJobs.run(()->monitor());main.postDelayed(this,20000L);}};
    private class Source implements LocationListener {
        final String provider;boolean listening;long requestedInterval;
        Source(String provider){this.provider=provider;}
        public void onLocationChanged(Location location){AppJobs.run(()->accept(this,location));}
        public void onProviderEnabled(String provider){AppJobs.run(()->monitor());}
        public void onProviderDisabled(String provider){AppJobs.run(()->monitor());}
        public void onStatusChanged(String provider,int status,Bundle extras){}
        void stop(){if(listening){manager.removeUpdates(this);listening=false;}}
        void start(){
            if(!manager.getAllProviders().contains(provider)||!manager.isProviderEnabled(provider)){stop();return;}
            long interval=20000L;for(Task task:Store.get(TrackingService.this).tasks)if(Store.active(task))interval=Math.min(interval,locationInterval(task.radius));
            if(listening&&requestedInterval!=interval)stop();
            if(!listening){manager.requestLocationUpdates(provider,interval,0f,this,Looper.getMainLooper());requestedInterval=interval;listening=true;Log.i("NearbyLocation","subscribe provider="+provider+" intervalMs="+interval);}
        }
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(running)return START_STICKY;
        // A system restart resumes the existing visit state; a user pause stays paused.
        if(intent==null&&!Store.get(this).wanted){stopSelf();return START_NOT_STICKY;}
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!Notifications.allowed(this)){
            AppJobs.run(()->Store.stop(this,"需要精确定位及任务通知权限"));stopSelf();return START_NOT_STICKY;
        }
        try{
            if(Build.VERSION.SDK_INT>=29)startForeground(1,Notifications.service(this,"正在获取新位置"),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(1,Notifications.service(this,"正在获取新位置"));
        }catch(RuntimeException failure){AppJobs.run(()->Store.stop(this,"无法启动位置会话，请重新打开应用检查授权"));stopSelf();return START_NOT_STICKY;}
        running=true;instance=this;destroyed=false;manager=getSystemService(LocationManager.class);
        trackingWake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"nearby:tracking");
        trackingWake.setReferenceCounted(false);
        trackingWake.acquire(10*60*1000L);
        Log.i("NearbyLocation","service_start restored="+(intent==null));
        gps=new Source(LocationManager.GPS_PROVIDER);network=new Source(LocationManager.NETWORK_PROVIDER);
        startedElapsed=SystemClock.elapsedRealtime();lastGpsElapsed=0;
        AppJobs.run(()->{
            if(destroyed)return;
            if(!Store.hasActive(Store.get(this))){Store.stopIfIdle(this);return;}
            if(!Store.get(this).wanted)Store.startSession(this);monitor();
        });
        main.postDelayed(tick,20000L);return START_STICKY;
    }
    private void monitor(){
        if(destroyed||!running)return;
        Store.State s=Store.get(this);
        if(!s.wanted||!Store.hasActive(s)){
            gps.stop();network.stop();
            if(trackingWake!=null&&trackingWake.isHeld())trackingWake.release();
            // Posted after beginRing on the same handler, even for notification-only mode.
            main.post(()->{
                if(!destroyed&&!AlarmSession.active&&!Store.get(this).wanted)stopSelf();
            });
            return;
        }
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!Notifications.allowed(this)){Store.stop(this,"定位或任务通知权限不可用");return;}
        try{
            if(trackingWake!=null)trackingWake.acquire(10*60*1000L);
            boolean gpsEnabled=manager.getAllProviders().contains(LocationManager.GPS_PROVIDER)&&manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
            if(gpsEnabled)gps.start();else gps.stop();
            // Do not wait two minutes for the first GPS fix before trying network location.
            if(!gpsEnabled||lastGpsElapsed==0||SystemClock.elapsedRealtime()-lastGpsElapsed>MAX_FIX_AGE)network.start();else network.stop();
            if(!gps.listening&&!network.listening){s.reason="系统定位已关闭，等待你开启";Store.save(this);return;}
            if(!validFix(s.realFix,System.currentTimeMillis()))s.reason=lastRejection.isEmpty()?"正在同时获取 GPS / 网络位置":lastRejection;
            updateNotification(s.reason);
            Store.deliver(this);
        }catch(SecurityException failure){Store.stop(this,"定位权限已失效");}
        catch(RuntimeException failure){s.reason="位置来源暂不可用，请检查系统定位";Store.save(this);}
    }
    private void accept(Source source,Location location){
        if(destroyed||!running||!source.listening||!Store.get(this).wanted)return;
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!Notifications.allowed(this)){Store.stop(this,"定位或任务通知权限不可用");return;}
        Fix raw=LocationProbe.fromLocation(location);
        if(raw==null){
            Store.State state=Store.get(this);
            if(!validFix(state.realFix,System.currentTimeMillis())){
                String reason=location.hasAccuracy()&&location.getAccuracy()>150?"已收到位置，精度约 "+Math.round(location.getAccuracy())+" 米；等待 150 米以内的位置":"已收到的位置过旧或无效，正在等待新位置";
                if(!reason.equals(lastRejection)){lastRejection=reason;state.reason=reason;Store.save(this);}
            }
            return;
        }
        if(Store.get(this).realFix!=null&&raw.time<=Store.get(this).realFix.time)return;
        if(source==gps){lastGpsElapsed=SystemClock.elapsedRealtime();network.stop();}
        lastRejection="";
        if(!receivedFix){receivedFix=true;Log.i("NearbyLocation","session_first_fix provider="+source.provider+" elapsedMs="+(SystemClock.elapsedRealtime()-startedElapsed)+" accuracy="+Math.round(raw.accuracy));}
        Fix gcj=Store.needsGcj(Store.get(this))?Coordinates.convert(this,raw):null;
        Store.acceptFix(this,raw,gcj);
        Log.i("NearbyLocation","accepted provider="+source.provider+" ageMs="+(System.currentTimeMillis()-raw.time));
        if(Store.get(this).wanted)updateNotification("位置精度约 "+Math.round(raw.accuracy)+" 米 · 可随时暂停");
    }
    private void updateNotification(String text){
        // A regular location tick must not replace the visible alarm stop button.
        Task task=Store.find(Store.get(this),AlarmSession.taskId);
        getSystemService(NotificationManager.class).notify(1,AlarmSession.active?Notifications.ringing(this,task):Notifications.service(this,text));
    }
    static void ring(Task task){TrackingService service=instance;if(service!=null)service.main.post(()->service.beginRing(task));}
    static void rulesChanged(){TrackingService service=instance;if(service!=null&&running)AppJobs.run(service::monitor);}
    static boolean preview(){TrackingService service=instance;if(service==null||!running)return false;service.main.post(()->service.beginRing(null));return true;}
    private void beginRing(Task requested){
            TrackingService service=this;boolean test=requested==null;
            Task current=test?null:Store.find(Store.get(service),requested.id);
            if(destroyed||!running||!Notifications.allowed(service))return;
            // Only the exact task just delivered may ring after it becomes completed.
            if(!test&&current!=requested)return;
            String mode=AlarmSettings.mode(service);
            if(mode.equals("notification"))return; // The arrival notification was already posted.
            try{
                AlarmSession.stop();
                if(Build.VERSION.SDK_INT>=29)service.startForeground(1,Notifications.ringing(service,current),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION|ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                else service.startForeground(1,Notifications.ringing(service,current));
                AlarmSession.begin(service,test?"":current.id,test?0:current.revision,test?"提醒效果测试":current.title,test,mode,()->{
                    if(service.destroyed||!running)return;
                    if(!Store.get(service).wanted){rulesChanged();return;}
                    try{if(Build.VERSION.SDK_INT>=29)service.startForeground(1,Notifications.service(service,"位置提醒运行中"),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);else service.startForeground(1,Notifications.service(service,"位置提醒运行中"));}catch(RuntimeException ignored){}
                });
            }catch(RuntimeException failure){AppJobs.run(()->{Store.get(service).reason="持续提醒启动失败，待办通知仍已发送";Store.save(service);});}
    }
    @Override public void onDestroy(){
        Log.i("NearbyLocation","service_destroy wanted="+Store.get(this).wanted);
        destroyed=true;running=false;if(instance==this)instance=null;AlarmSession.stopHost(this);main.removeCallbacksAndMessages(null);
        if(trackingWake!=null){if(trackingWake.isHeld())trackingWake.release();trackingWake=null;}
        AppJobs.run(()->{
            if(gps!=null)gps.stop();if(network!=null)network.stop();
            Store.State s=Store.get(this);s.cache.invalidate();
            if(s.wanted)s.reason="位置会话已停止，请重新开启";Store.save(this);
        });
        stopForeground(true);super.onDestroy();
    }
}
