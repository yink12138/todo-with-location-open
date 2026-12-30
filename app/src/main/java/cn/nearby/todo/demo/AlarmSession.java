package cn.nearby.todo.demo;

import android.app.Service;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import org.json.JSONObject;

/** One bounded alarm, hosted by an existing foreground service. All mutations run on main. */
final class AlarmSession {
    static final Handler main=new Handler(Looper.getMainLooper());
    static volatile boolean active,preview,playing,vibrationRequested;
    static volatile String taskId="",title="",error="";
    static volatile long revision,endsAt,generation;
    private static Service host;private static Runnable stopped,timeout,vibrationPulse;
    private static MediaPlayer player;private static Vibrator vibrator;private static AudioManager audio;
    private static AudioFocusRequest focus;private static PowerManager.WakeLock wake;
    private static final AudioAttributes ATTRS=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    static void begin(Service service,String id,long rev,String text,boolean test,Runnable onStop){
        begin(service,id,rev,text,test,AlarmSettings.mode(service),onStop);
    }
    static void begin(Service service,String id,long rev,String text,boolean test,String mode,Runnable onStop){
        stop();host=service;taskId=id;revision=rev;title=text;preview=test;error="";active=true;generation++;stopped=onStop;endsAt=SystemClock.elapsedRealtime()+AlarmSettings.DURATION;
        try{wake=service.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"nearby:alarm");wake.acquire(AlarmSettings.DURATION+5000);}catch(RuntimeException failure){error="无法保持持续提醒，请检查省电设置";}
        timeout=AlarmSession::stop;main.postDelayed(timeout,AlarmSettings.DURATION);
        if(AlarmSettings.vibrate(mode))startVibration(service);
        if(AlarmSettings.sound(mode)){
            audio=service.getSystemService(AudioManager.class);
            long token=generation;
            focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(ATTRS).setOnAudioFocusChangeListener(change->{if(active&&generation==token&&(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))stop();},main).build();
            try{if(audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED)play(AlarmSettings.uri(service),true);else error="系统暂未允许播放铃声，请检查通话或勿扰状态";}
            catch(RuntimeException failure){error="系统限制了铃声播放，请检查后台与勿扰设置";}
        }
        if(!test)AlarmActivity.showActive();
        Log.i("NearbyAlarm","start preview="+test+" durationMs="+AlarmSettings.DURATION+" generation="+generation);
        changed(service);
    }
    private static void startVibration(Service service){
        try{
            if(service.checkSelfPermission(android.Manifest.permission.VIBRATE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){error="缺少震动权限，请重新安装应用";return;}
            vibrator=service.getSystemService(Vibrator.class);
            if(vibrator==null||!vibrator.hasVibrator()){error="此设备没有可用的震动器";return;}
            long token=generation;
            // Keep each pulse finite; only this bounded alarm session schedules the next one.
            // The session timeout and stop action cancel both the next pulse and current effect.
            vibrationPulse=new Runnable(){@Override public void run(){
                if(!active||generation!=token||vibrator==null)return;
                try{vibrator.vibrate(VibrationEffect.createOneShot(700,VibrationEffect.DEFAULT_AMPLITUDE),ATTRS);vibrationRequested=true;main.postDelayed(this,1000);}
                catch(RuntimeException failure){vibrationRequested=false;error="系统限制了震动";Log.w("NearbyAlarm","vibration request failed",failure);changed(service);}
            }};
            vibrationPulse.run();Log.i("NearbyAlarm","vibration_pulses_requested generation="+generation);
        }catch(RuntimeException failure){error="系统限制了震动";Log.w("NearbyAlarm","vibration unavailable",failure);}
    }
    private static void play(Uri uri,boolean fallbackAllowed){
        Service context=host;if(!active||context==null)return;
        try{
            MediaPlayer next=new MediaPlayer();player=next;next.setAudioAttributes(ATTRS);next.setWakeMode(context,PowerManager.PARTIAL_WAKE_LOCK);next.setDataSource(context,uri);
            next.setOnPreparedListener(mp->{if(active&&player==mp){try{mp.setLooping(true);mp.start();playing=true;changed(context);Log.i("NearbyAlarm","audio_loop_started generation="+generation);}catch(RuntimeException failure){player=null;mp.release();playing=false;error="铃声播放失败，请更换铃声";changed(context);}}});
            next.setOnErrorListener((mp,what,extra)->{if(player==mp){player=null;playing=false;mp.release();if(active&&fallbackAllowed){error="所选铃声不可用，已尝试系统闹钟铃声";play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),false);}else{error="铃声播放失败，请更换铃声";changed(context);}}return true;});
            next.prepareAsync();
        }catch(Exception failure){
            if(player!=null){player.release();player=null;}playing=false;
            if(fallbackAllowed){error="所选铃声不可用，已尝试系统闹钟铃声";play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),false);}else{error="铃声播放失败，请更换铃声";changed(context);}
        }
    }
    static void stop(){
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(AlarmSession::stop);return;}
        if(!active&&host==null)return;
        Service previous=host;Runnable callback=stopped;active=false;playing=false;vibrationRequested=false;host=null;stopped=null;endsAt=0;
        if(timeout!=null){main.removeCallbacks(timeout);timeout=null;}
        if(vibrationPulse!=null){main.removeCallbacks(vibrationPulse);vibrationPulse=null;}
        if(player!=null){try{player.stop();}catch(RuntimeException ignored){}player.release();player=null;}
        if(vibrator!=null){vibrator.cancel();vibrator=null;}
        if(audio!=null&&focus!=null){audio.abandonAudioFocusRequest(focus);focus=null;audio=null;}
        if(wake!=null){if(wake.isHeld())wake.release();wake=null;}
        Log.i("NearbyAlarm","stop generation="+generation);
        if(callback!=null)callback.run();if(previous!=null)changed(previous);
    }
    static void stopTask(String id,long rev){main.post(()->{if(active&&taskId.equals(id)&&(rev<0||revision==rev))stop();});}
    static void stopHost(Service service){if(host==service)stop();}
    static void changed(Context c){c.sendBroadcast(new android.content.Intent(Store.CHANGED).setPackage(c.getPackageName()));}
    static JSONObject snapshot(){JSONObject o=Store.object();Store.put(o,"active",active);Store.put(o,"preview",preview);Store.put(o,"playing",playing);Store.put(o,"vibrationRequested",vibrationRequested);Store.put(o,"title",title);Store.put(o,"taskId",taskId);Store.put(o,"revision",revision);Store.put(o,"generation",generation);Store.put(o,"remainingSeconds",Math.max(0,(endsAt-SystemClock.elapsedRealtime()+999)/1000));Store.put(o,"error",error);return o;}
}
