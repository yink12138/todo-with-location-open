package cn.nearby.todo.demo;

import android.content.*;
import org.json.*;
import java.util.*;
import static cn.nearby.todo.demo.RuleEngine.*;

final class Store {
    static final String CHANGED="cn.nearby.todo.demo.CHANGED";
    static class State {
        String key="", reason="尚未开启位置提醒";
        boolean consent, wanted;
        private String appMapKey="";
        boolean hasAppMapKey(){return !appMapKey.isEmpty();}
        String effectiveMapKey(){return hasAppMapKey()?appMapKey:key;}
        final CandidatePolicy cache=new CandidatePolicy();
        final List<Task> tasks=new ArrayList<>();
        final List<Place> places=new ArrayList<>();
        final List<JSONObject> events=new ArrayList<>();
        Fix realFix,gcjFix; // Live samples intentionally not restored from disk.
        Fix searchCenter;String searchCenterName="";boolean customSearchCenter;
    }
    private static State memory;
    static synchronized State get(Context c) {
        if(memory!=null)return memory;
        State s=new State();
        String saved=c.getSharedPreferences("nearby-v1",0).getString("state","");
        if(!saved.isEmpty()) {
            try {
                JSONObject o=new JSONObject(saved);
                s.key=o.optString("key");s.consent=o.optBoolean("consent");
                s.wanted=o.optBoolean("wanted");s.reason="位置会话待重新开启";
                JSONArray ts=o.optJSONArray("tasks"), ps=o.optJSONArray("places"), es=o.optJSONArray("events");
                if(ts!=null)for(int i=0;i<ts.length();i++){Task t=taskParse(ts.getJSONObject(i));if(t.domain.equals("real"))s.tasks.add(t);}
                JSONObject origin=o.optJSONObject("searchCenter");if(origin!=null){s.searchCenter=new Fix();s.searchCenter.lat=origin.optDouble("lat",Double.NaN);s.searchCenter.lon=origin.optDouble("lon",Double.NaN);s.searchCenter.system="GCJ02";s.searchCenter.domain="real";s.searchCenterName=origin.optString("name");s.customSearchCenter=origin.optBoolean("custom");}
                if(ps!=null)for(int i=0;i<ps.length();i++){Place p=placeParse(ps.getJSONObject(i));if(p.domain.equals("real"))s.places.add(p);}
                if(es!=null)for(int i=0;i<es.length();i++){JSONObject e=es.getJSONObject(i);if(e.has("delivery"))s.events.add(e);}
                JSONObject cache=o.optJSONObject("cache");
                if(cache!=null){s.cache.attemptedAt=cache.optLong("attemptedAt");s.cache.fetchedAt=cache.optLong("fetchedAt");s.cache.centerLat=cache.optDouble("lat",0);s.cache.centerLon=cache.optDouble("lon",0);s.cache.blocked=cache.optBoolean("blocked");s.cache.result=cache.optString("result","STALE");s.cache.error=cache.optString("error");}
            }catch(JSONException e){throw new IllegalStateException("本地数据无法读取，原数据已保留",e);}
        }
        // The optional Gradle resource is absent in unconfigured and offline demo builds.
        int keyId=c.getResources().getIdentifier("shunshou_amap_android_key","string",c.getPackageName());
        if(keyId!=0)s.appMapKey=c.getString(keyId);
        memory=s;return s;
    }
    static JSONObject object(){return new JSONObject();}
    static void put(JSONObject o,String key,Object value){try{o.put(key,value);}catch(JSONException e){throw new IllegalStateException(e);}}
    static JSONObject placeJson(Place p){
        JSONObject o=object();put(o,"id",p.id);put(o,"name",p.name);put(o,"address",p.address);put(o,"lat",p.lat);put(o,"lon",p.lon);put(o,"system",p.system);put(o,"domain",p.domain);put(o,"category",p.category);put(o,"fetchedAt",p.fetchedAt);return o;
    }
    static Place placeParse(JSONObject o){
        Place p=new Place();p.id=o.optString("id");p.name=o.optString("name");p.address=o.optString("address");p.lat=o.optDouble("lat",Double.NaN);p.lon=o.optDouble("lon",Double.NaN);p.system=o.optString("system","WGS84");p.domain=o.optString("domain","real");p.category=o.optString("category");p.fetchedAt=o.optLong("fetchedAt");return p;
    }
    static JSONObject taskJson(Task t){
        JSONObject o=object();put(o,"id",t.id);put(o,"revision",t.revision);put(o,"title",t.title);put(o,"kind",t.kind);put(o,"placeId",t.placeId);put(o,"category",t.category);put(o,"trigger",t.trigger);put(o,"radius",t.radius);put(o,"state",t.state);put(o,"domain",t.domain);put(o,"lastAuto",t.lastAuto);
        put(o,"start",t.start);put(o,"end",t.end);put(o,"expires",t.expires);
        JSONObject visits=object();
        for(Map.Entry<String,Visit> entry:t.visits.entrySet()){Visit v=entry.getValue();JSONObject j=object();put(j,"inside",v.inside);put(j,"outsideSamples",v.outsideSamples);put(j,"number",v.number);put(j,"notified",v.notified);put(j,"lastSampleTime",v.lastSampleTime);put(visits,entry.getKey(),j);}
        put(o,"visits",visits);return o;
    }
    static Task taskParse(JSONObject o){
        Task t=new Task();t.id=o.optString("id",UUID.randomUUID().toString());t.revision=o.optLong("revision",1);t.title=o.optString("title");t.kind=o.optString("kind","fixed");t.placeId=o.optString("placeId");t.category=o.optString("category","market");t.trigger=o.optString("trigger","arrive");t.radius=o.optInt("radius",300);t.state=o.optString("state","active");t.domain=o.optString("domain","real");t.lastAuto=o.optLong("lastAuto");
        t.start=o.optString("start");t.end=o.optString("end");t.expires=o.optLong("expires");
        JSONObject visits=o.optJSONObject("visits");
        if(visits!=null)for(Iterator<String> it=visits.keys();it.hasNext();){String key=it.next();JSONObject j=visits.optJSONObject(key);if(j==null)continue;Visit v=new Visit();v.inside=j.optInt("inside",-1);v.outsideSamples=j.optInt("outsideSamples");v.number=j.optInt("number");v.notified=j.optBoolean("notified");v.lastSampleTime=j.optLong("lastSampleTime");t.visits.put(key,v);}
        return t;
    }
    static boolean supported(Task t){return t.domain.equals("real")&&t.trigger.equals("arrive")&&validRadius(t.radius)&&t.start.isEmpty()&&t.end.isEmpty()&&t.expires==0&&t.kind.equals("fixed");}
    static boolean active(Task t){return supported(t)&&t.state.equals("active");}
    static boolean hasActive(State s){for(Task t:s.tasks)if(active(t))return true;return false;}
    static boolean hasCategory(State s){for(Task t:s.tasks)if(active(t)&&t.kind.equals("category"))return true;return false;}
    static boolean needsGcj(State s){for(Task t:s.tasks)if(active(t)){Place p=findPlace(s,t.placeId);if(p!=null&&p.system.equals("GCJ02"))return true;}return false;}
    static Task find(State s,String id){for(Task t:s.tasks)if(t.id.equals(id))return t;return null;}
    static Place findPlace(State s,String id){for(Place p:s.places)if(p.id.equals(id))return p;return null;}
    static synchronized JSONObject serialize(State s,boolean secrets){
        JSONObject o=object();put(o,"schema",2);put(o,"wanted",s.wanted);put(o,"reason",s.reason);put(o,"consent",s.consent);put(o,"appMapKey",s.hasAppMapKey());put(o,"keyConfigured",!s.effectiveMapKey().isEmpty());if(secrets)put(o,"key",s.key);
        JSONArray ts=new JSONArray(),ps=new JSONArray();for(Task t:s.tasks)ts.put(taskJson(t));for(Place p:s.places)ps.put(placeJson(p));put(o,"tasks",ts);put(o,"places",ps);
        if(s.searchCenter!=null){JSONObject origin=object();put(origin,"lat",s.searchCenter.lat);put(origin,"lon",s.searchCenter.lon);put(origin,"name",s.searchCenterName);put(origin,"custom",s.customSearchCenter);put(o,"searchCenter",origin);}
        JSONObject cache=object();put(cache,"attemptedAt",s.cache.attemptedAt);put(cache,"fetchedAt",s.cache.fetchedAt);put(cache,"lat",s.cache.centerLat);put(cache,"lon",s.cache.centerLon);put(cache,"blocked",s.cache.blocked);put(cache,"result",s.cache.result);put(cache,"error",s.cache.error);put(o,"cache",cache);
        if(secrets)put(o,"events",new JSONArray(s.events));
        return o;
    }
    static synchronized void save(Context c){
        State s=get(c);
        if(!c.getSharedPreferences("nearby-v1",0).edit().putString("state",serialize(s,true).toString()).commit()){memory=null;throw new IllegalStateException("保存失败，请检查存储空间");}
        c.sendBroadcast(new Intent(CHANGED).setPackage(c.getPackageName()));
    }
    static void invalidateEvents(State s,String taskId){for(JSONObject e:s.events)if(taskId==null||e.optString("taskId").equals(taskId))put(e,"delivery","DISCARDED");}
    static synchronized boolean complete(Context c,String taskId,long revision){
        State s=get(c);Task t=find(s,taskId);
        if(t==null||t.revision!=revision||!t.state.equals("active"))return false;
        t.state="completed";t.snoozeUntil=0;invalidateEvents(s,t.id);save(c);Notifications.cancel(c,t.id);stopIfIdle(c);return true;
    }
    static synchronized boolean delete(Context c,String taskId,long revision){
        State s=get(c);Task t=find(s,taskId);if(t==null||t.revision!=revision)return false;
        s.tasks.remove(t);invalidateEvents(s,t.id);if(!hasCategory(s))s.cache.invalidate();save(c);Notifications.cancel(c,t.id);stopIfIdle(c);return true;
    }
    static synchronized void stop(Context c,String reason){
        AlarmSession.stop();
        State s=get(c);s.wanted=false;s.reason=reason;s.cache.invalidate();invalidateEvents(s,null);save(c);Notifications.cancelTasks(c);c.stopService(new Intent(c,TrackingService.class));
    }
    static synchronized void stopIfIdle(Context c){
        State s=get(c);
        if(hasActive(s))return;
        // The last arrival notification and its alarm outlive location tracking.
        if(s.wanted){s.wanted=false;s.reason="没有进行中的位置待办";save(c);}
        TrackingService.rulesChanged();
    }
    static synchronized void setSearchCenter(Context c,Fix fix,String name,boolean custom){State s=get(c);s.searchCenter=fix;s.searchCenterName=name;s.customSearchCenter=custom;save(c);}
    static synchronized void startSession(Context c){
        State s=get(c);for(Task t:s.tasks)beginSession(t);s.realFix=null;s.gcjFix=null;s.cache.invalidate();s.wanted=true;s.reason="正在获取新位置";save(c);
    }
    static synchronized void saveTask(Context c,JSONObject input){
        State s=get(c);Task old=find(s,input.optString("id"));
        if(old==null&&!input.optString("id").isEmpty())throw new IllegalArgumentException("任务已删除，请重新新建");
        if(old!=null&&input.optLong("revision",0)!=old.revision)throw new IllegalArgumentException("任务已更新，请重新打开");
        String title=input.optString("title").trim(), kind=input.optString("kind");
        if(title.isEmpty()||title.length()>100)throw new IllegalArgumentException("事项需为 1—100 字");
        if(!kind.equals("fixed"))throw new IllegalArgumentException("请先选定一家门店或具体地点");
        double requestedRadius=input.has("radius")?input.optDouble("radius",Double.NaN):old==null?DEFAULT_RADIUS:old.radius;
        if(!validRadius(requestedRadius))throw new IllegalArgumentException("提醒范围需为 10–500 米的整数");
        Task t=new Task();t.domain="real";t.title=title;t.kind=kind;t.radius=(int)requestedRadius;t.category="market";t.id=old==null?UUID.randomUUID().toString():old.id;t.revision=old==null?1:old.revision+1;t.state=old==null?"active":old.state;t.lastAuto=old==null?0:old.lastAuto;
        if(kind.equals("fixed")){
            JSONObject choice=input.optJSONObject("place");if(choice==null)throw new IllegalArgumentException("请选择地点");
            Place p=placeParse(choice);
            if(!Double.isFinite(p.lat)||!Double.isFinite(p.lon)||Math.abs(p.lat)>90||Math.abs(p.lon)>180||p.name.trim().isEmpty()||(!p.system.equals("WGS84")&&!p.system.equals("GCJ02")))throw new IllegalArgumentException("地点无效");
            Place previous=old==null?null:findPlace(s,old.placeId);
            if(previous!=null&&previous.lat==p.lat&&previous.lon==p.lon&&previous.system.equals(p.system)){t.placeId=previous.id;previous.name=p.name;previous.address=p.address;}
            else {p.id="fixed-"+UUID.randomUUID();p.domain="real";p.category="";s.places.add(p);t.placeId=p.id;}
        }
        boolean same=old!=null&&old.kind.equals(t.kind)&&old.placeId.equals(t.placeId)&&old.radius==t.radius&&supported(old);
        if(same)t.visits=old.visits;
        else {Fix f=kind.equals("fixed")&&findPlace(s,t.placeId).system.equals("WGS84")?s.realFix:s.gcjFix;if(validFix(f,System.currentTimeMillis()))evaluate(t,s.places,f,System.currentTimeMillis());}
        if(old!=null){s.tasks.remove(old);invalidateEvents(s,old.id);}
        s.tasks.add(0,t);s.wanted=hasActive(s);if(!hasCategory(s))s.cache.invalidate();save(c);if(old!=null)Notifications.cancel(c,old.id);stopIfIdle(c);TrackingService.rulesChanged();
    }
    static synchronized void acceptFix(Context c,Fix raw,Fix gcj){
        State s=get(c);long now=System.currentTimeMillis();if(!s.wanted||!TrackingService.running||!validFix(raw,now))return;
        if(s.realFix!=null&&raw.time<=s.realFix.time)return;
        s.realFix=raw;s.gcjFix=gcj;s.reason="位置会话运行中";
        for(Task t:s.tasks)if(active(t)){
            List<Hit> hits=new ArrayList<>(evaluate(t,s.places,raw,now));if(gcj!=null)hits.addAll(evaluate(t,s.places,gcj,now));
            for(Hit h:hits){
                JSONObject e=object();put(e,"id",t.id+":"+t.revision+":"+h.place.id+":"+t.visits.get(h.place.id).number);put(e,"taskId",t.id);put(e,"revision",t.revision);put(e,"placeId",h.place.id);put(e,"createdAt",now);put(e,"fixTime",raw.time);put(e,"distance",h.distance);put(e,"delivery","PENDING");s.events.add(e);
            }
        }
        while(s.events.size()>50)s.events.remove(0);
        save(c);deliver(c);
    }
    static synchronized void deliver(Context c){
        State s=get(c);long now=System.currentTimeMillis();if(!s.wanted||!TrackingService.running||!Notifications.allowed(c))return;
        boolean changed=false;
        List<Task> submitted=new ArrayList<>();
        for(JSONObject e:s.events)if(e.optString("delivery").equals("PENDING")){
            Task t=find(s,e.optString("taskId"));Place p=findPlace(s,e.optString("placeId"));
            Fix f=p!=null&&p.system.equals("WGS84")?s.realFix:s.gcjFix;
            boolean usable=t!=null&&active(t)&&t.revision==e.optLong("revision")&&p!=null&&validFix(f,now)&&f.accuracy<=t.radius&&e.optLong("fixTime")<=now&&now-e.optLong("fixTime")<=MAX_FIX_AGE&&withinRadius(distance(f.lat,f.lon,p.lat,p.lon),t.radius)&&p.system.equals(f.system);
            if(!usable){put(e,"delivery","DISCARDED");changed=true;continue;}
            try{
                if(submitOnce(t,e.optLong("revision"),()->Notifications.post(c,t,p,e.optDouble("distance")))){
                    put(e,"delivery","SUBMITTED");
                    submitted.add(t);
                    changed=true;
                }
            }catch(RuntimeException failure){s.reason="通知投递失败，等待重试";}
        }
        if(!submitted.isEmpty()&&!hasActive(s)){
            s.wanted=false;
            s.reason="没有进行中的位置待办";
        }
        if(changed)save(c);
        for(Task task:submitted)TrackingService.ring(task);
        if(!submitted.isEmpty())TrackingService.rulesChanged();
    }
}
