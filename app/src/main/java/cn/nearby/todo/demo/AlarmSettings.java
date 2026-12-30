package cn.nearby.todo.demo;

import android.content.*;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.media.RingtoneManager;
import android.net.Uri;
import org.json.*;

final class AlarmSettings {
    static final long DURATION=30000L;
    static String mode(Context c){return c.getSharedPreferences("nearby-alert",0).getString("mode","both");}
    static boolean validMode(String mode){return mode.equals("both")||mode.equals("sound")||mode.equals("vibrate")||mode.equals("notification");}
    static String combine(boolean sound,boolean vibrate){return sound?(vibrate?"both":"sound"):(vibrate?"vibrate":"notification");}
    static boolean sound(String mode){return mode.equals("both")||mode.equals("sound");}
    static boolean vibrate(String mode){return mode.equals("both")||mode.equals("vibrate");}
    static boolean sound(Context c){return sound(mode(c));}
    static boolean vibrate(Context c){return vibrate(mode(c));}
    static Uri uri(Context c){String value=c.getSharedPreferences("nearby-alert",0).getString("uri","");return value.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM):Uri.parse(value);}
    static String name(Context c){return c.getSharedPreferences("nearby-alert",0).getString("name","系统默认闹钟铃声");}
    static void mode(Context c,String mode){
        if(!validMode(mode))throw new IllegalArgumentException("请选择铃声和震动方式");
        if(!c.getSharedPreferences("nearby-alert",0).edit().putString("mode",mode).commit())throw new IllegalStateException("提醒设置保存失败");
    }
    static void sound(Context c,Uri uri,String name){
        if(!c.getSharedPreferences("nearby-alert",0).edit().putString("uri",uri==null?"":uri.toString()).putString("name",name).commit())throw new IllegalStateException("铃声保存失败");
    }
    static JSONArray tones(Context c){
        JSONArray list=new JSONArray();Uri chosen=uri(c);boolean matched=false;
        for(int type:new int[]{RingtoneManager.TYPE_ALARM,RingtoneManager.TYPE_RINGTONE}){
            RingtoneManager manager=new RingtoneManager(c);manager.setType(type);Cursor cursor=manager.getCursor();
            if(cursor==null)continue;
            int seen=0;
            if(cursor.moveToFirst())do{
                if(seen++>=30)break;
                Uri item=manager.getRingtoneUri(cursor.getPosition());if(item==null)continue;
                String title=cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX);if(title==null||title.isEmpty())title="未命名铃声";
                boolean current=same(chosen,item);matched=matched||current;
                addTone(list,title,item.toString(),duration(c,item),current);
            }while(cursor.moveToNext());
            if(list.length()>0)break;
        }
        if(!matched){
            JSONArray withCurrent=new JSONArray();addTone(withCurrent,name(c),chosen.toString(),duration(c,chosen),true);
            try{for(int i=0;i<list.length();i++)withCurrent.put(list.get(i));}catch(JSONException failure){throw new IllegalStateException(failure);}
            return withCurrent;
        }
        return list;
    }
    static void addTone(JSONArray list,String name,String uri,long duration,boolean current){
        JSONObject item=new JSONObject();
        try{item.put("name",name);item.put("uri",uri);item.put("durationMs",duration);item.put("current",current);}catch(JSONException failure){throw new IllegalStateException(failure);}
        list.put(item);
    }
    static boolean same(Uri a,Uri b){return a!=null&&b!=null&&a.toString().equals(b.toString());}
    static long duration(Context c,Uri uri){
        if(uri==null)return 0;MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try{reader.setDataSource(c,uri);String value=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);return value==null?0:Long.parseLong(value);}
        catch(Exception ignored){return 0;}
        finally{try{reader.release();}catch(Exception ignored){}}
    }
}
