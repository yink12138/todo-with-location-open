package cn.nearby.todo.demo;

import android.content.Context;
import android.location.*;
import android.os.*;
import android.util.Log;
import java.util.*;
import java.util.function.Consumer;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Foreground selection may reuse a recent accurate fix; reminders still require live samples. */
final class LocationProbe implements LocationListener {
    static final long CACHE_MAX_AGE=30000L;
    static final double CACHE_MAX_ACCURACY=50;
    final Context context;final LocationManager manager;final Handler main=new Handler(Looper.getMainLooper());
    Consumer<Fix> callback;Consumer<String> progress;Runnable timeout,waiting;boolean finished;
    String detail="";long started,requestedNanos;boolean freshOnly,ignoredPrevious;
    LocationProbe(Context c){context=c;manager=c.getSystemService(LocationManager.class);}
    static Fix fromLocation(Location location){
        if(location==null)return null;
        long age=(SystemClock.elapsedRealtimeNanos()-location.getElapsedRealtimeNanos())/1000000;
        if(age<0||age>MAX_FIX_AGE)return null;
        Fix f=new Fix();f.domain="real";f.lat=location.getLatitude();f.lon=location.getLongitude();f.time=location.getTime();f.accuracy=location.hasAccuracy()?location.getAccuracy():Double.NaN;
        return validFix(f,System.currentTimeMillis())?f:null;
    }
    static boolean reusable(Fix f,long now){return validFix(f,now)&&now-f.time<=CACHE_MAX_AGE&&f.accuracy<=CACHE_MAX_ACCURACY;}
    void start(Consumer<Fix> result){start(result,text->{});}
    void start(Consumer<Fix> result,Consumer<String> status){
        start(result,status,false);
    }
    void start(Consumer<Fix> result,Consumer<String> status,boolean fresh){
        callback=result;progress=status;finished=false;detail="";freshOnly=fresh;ignoredPrevious=false;requestedNanos=SystemClock.elapsedRealtimeNanos();started=SystemClock.elapsedRealtime();
        List<String> enabled=new ArrayList<>();
        try{
            for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})
                if(manager.getAllProviders().contains(provider)&&manager.isProviderEnabled(provider))enabled.add(provider);
            if(enabled.isEmpty()){detail="系统定位未开启，请先打开手机定位";finish(null);return;}
            long now=System.currentTimeMillis();Fix cached=null;
            if(!freshOnly){
                synchronized(Store.class){Fix memory=Store.get(context).realFix;if(reusable(memory,now))cached=memory;}
                for(String provider:enabled){
                    Fix candidate=fromLocation(manager.getLastKnownLocation(provider));
                    if(reusable(candidate,now)&&(cached==null||candidate.time>cached.time))cached=candidate;
                }
            }
            if(cached!=null){Log.i("NearbyLocation","probe_cache ageMs="+(now-cached.time)+" accuracy="+Math.round(cached.accuracy));finish(cached);return;}
            status.accept(freshOnly?"正在重新定位，不使用已有位置；最多等待 30 秒":"正在获取新位置（GPS / 网络），最多等待 30 秒");
            timeout=()->{detail="获取位置超时（30 秒）。"+(detail.isEmpty()?"请检查定位开关，或移至室外重试":detail);finish(null);};main.postDelayed(timeout,30000);
            waiting=()->status.accept(detail.isEmpty()?"仍在等待新位置，请保持页面打开；室内可移至窗边或室外":detail);main.postDelayed(waiting,8000);
            boolean subscribed=false;
            for(String provider:enabled){
                try{manager.requestLocationUpdates(provider,1000,0,this,Looper.getMainLooper());subscribed=true;}
                catch(IllegalArgumentException unavailable){/* Another enabled provider can still succeed. */}
            }
            Log.i("NearbyLocation","probe_start fresh="+freshOnly+" providers="+enabled);
            if(!subscribed){detail="位置来源暂不可用，请检查系统定位";finish(null);}
        }catch(SecurityException denied){detail="精确定位权限不可用，请到系统设置中检查授权";finish(null);}
    }
    public void onLocationChanged(Location location){
        if(finished)return;
        if(freshOnly&&location.getElapsedRealtimeNanos()<requestedNanos){
            if(!ignoredPrevious){ignoredPrevious=true;Log.i("NearbyLocation","probe_previous_fix_ignored");}
            detail="已忽略已有位置，正在等待本次请求后采集的新位置";
            if(progress!=null)progress.accept(detail);return;
        }
        Fix f=fromLocation(location);
        if(f!=null){Log.i("NearbyLocation","probe_fix fresh="+freshOnly+" provider="+location.getProvider()+" elapsedMs="+(SystemClock.elapsedRealtime()-started)+" sampleAfterRequestMs="+((location.getElapsedRealtimeNanos()-requestedNanos)/1000000)+" accuracy="+Math.round(f.accuracy));finish(f);return;}
        detail=location.hasAccuracy()&&location.getAccuracy()>150?"已收到位置，精度约 "+Math.round(location.getAccuracy())+" 米；等待 150 米以内的位置":"已收到的位置过旧或无效，正在等待新位置";
        if(progress!=null)progress.accept(detail);
    }
    void finish(Fix fix){
        if(finished)return;finished=true;
        try{manager.removeUpdates(this);}catch(RuntimeException ignored){}
        if(timeout!=null)main.removeCallbacks(timeout);if(waiting!=null)main.removeCallbacks(waiting);
        Consumer<Fix> result=callback;callback=null;if(result!=null)result.accept(fix);
    }
    void cancel(){callback=null;finish(null);}
    public void onProviderEnabled(String p){}public void onProviderDisabled(String p){}public void onStatusChanged(String p,int s,Bundle b){}
}
