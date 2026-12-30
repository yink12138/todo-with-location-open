package cn.nearby.todo.demo;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.*;
import org.json.JSONObject;

/** Activity-only audition. Never persists a tone or changes the reminder switches. */
final class TonePreview {
    private final Context context;private final Runnable changed;
    private final Handler main=new Handler(Looper.getMainLooper());
    private MediaPlayer player;private AudioManager audio;private AudioFocusRequest focus;
    volatile boolean active,playing;volatile String uri="",name="",error="";private long generation;
    TonePreview(Context context,Runnable changed){this.context=context;this.changed=changed;}
    void start(String value,String title){
        stop();if(AlarmSession.active){error="请先停止当前提醒，再试听";changed.run();return;}
        Uri source=Uri.parse(value);if(!"content".equals(source.getScheme())&&!"android.resource".equals(source.getScheme())){error="不支持此铃声来源";changed.run();return;}
        active=true;uri=value;name=title;error="";long token=++generation;
        try{
            AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
            audio=context.getSystemService(AudioManager.class);
            focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).setOnAudioFocusChangeListener(change->{if(generation==token&&change<0)stop();},main).build();
            if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IllegalStateException();
            MediaPlayer next=new MediaPlayer();player=next;next.setAudioAttributes(attrs);next.setDataSource(context,source);
            next.setOnPreparedListener(mp->{if(player==mp&&active&&generation==token){try{mp.start();playing=true;changed.run();}catch(RuntimeException failure){fail();}}});
            next.setOnCompletionListener(mp->{if(player==mp)stop();});
            next.setOnErrorListener((mp,what,extra)->{if(player==mp)fail();return true;});
            main.postDelayed(()->{if(generation==token)stop();},10000L);next.prepareAsync();changed.run();
        }catch(Exception failure){fail();}
    }
    private void fail(){stop();error="铃声无法试听，请检查音量、通话状态或更换铃声";changed.run();}
    void stop(){generation++;main.removeCallbacksAndMessages(null);active=false;playing=false;
        if(player!=null){player.release();player=null;}
        if(audio!=null&&focus!=null)audio.abandonAudioFocusRequest(focus);audio=null;focus=null;changed.run();
    }
    JSONObject snapshot(){JSONObject o=Store.object();Store.put(o,"active",active);Store.put(o,"playing",playing);Store.put(o,"uri",uri);Store.put(o,"name",name);Store.put(o,"error",error);return o;}
}
