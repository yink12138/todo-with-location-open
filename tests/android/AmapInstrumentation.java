package cn.nearby.todo.demo;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Explicit emulator-only live SDK checks. Reads credentials only from private app storage. */
public final class AmapInstrumentation extends Instrumentation {
    Context context; LocationManager locations; MainActivity activity; Task selectedTask;String originalKey="";
    final JSONObject report=new JSONObject(); int checks;
    interface Condition { boolean ready() throws Exception; }
    <T> T io(Callable<T> work) throws Exception { return AppJobs.IO.submit(work).get(15,TimeUnit.SECONDS); }
    void put(String key,Object value) throws Exception { report.put(key,value); }
    void check(boolean ok,String message) { checks++;if(!ok)throw new AssertionError(message); }
    void stage(String text) { Bundle b=new Bundle();b.putString("stage",text);sendStatus(0,b); }
    void await(Condition condition,long timeout,String message) throws Exception {
        long until=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<until){if(condition.ready()){checks++;return;}Thread.sleep(150);}
        throw new AssertionError(message);
    }
    Fix fix(double lat,double lon) { Fix f=new Fix();f.lat=lat;f.lon=lon;f.accuracy=5;f.time=System.currentTimeMillis();f.domain="real";f.system="WGS84";return f; }
    void gps(Fix f) {
        Location l=new Location("gps");l.setLatitude(f.lat);l.setLongitude(f.lon);l.setAccuracy(5);
        l.setTime(System.currentTimeMillis());l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());locations.setTestProviderLocation("gps",l);
    }
    boolean notification(String id) {
        for(android.service.notification.StatusBarNotification n:context.getSystemService(NotificationManager.class).getActiveNotifications())if(id.equals(n.getTag()))return true;
        return false;
    }
    String safe(Throwable failure) {
        String text=failure.getClass().getSimpleName()+": "+String.valueOf(failure.getMessage());
        String key=Store.get(context).key;return key.isEmpty()?text:text.replace(key,"[REDACTED]");
    }
    MapGateway.Result search(String keyword,String city,Fix center) throws Exception {
        AtomicReference<MapGateway.Result> result=new AtomicReference<>();CountDownLatch done=new CountDownLatch(1);
        MapGateway.search(context,keyword,city,center,r->{result.set(r);done.countDown();});
        check(done.await(22,TimeUnit.SECONDS),"SDK callback timed out");return result.get();
    }
    @Override public void onCreate(Bundle args) { super.onCreate(args);start(); }
    @Override public void onStart() { new Thread(()->{
        context=getTargetContext();int status=Activity.RESULT_CANCELED;Bundle result=new Bundle();
        try { runChecks();put("result","PASS");status=Activity.RESULT_OK; }
        catch(Throwable failure) { try{put("result","FAIL");put("failure",safe(failure));}catch(Exception ignored){} }
        finally {
            try {
                io(()->{if(selectedTask!=null)Store.complete(context,selectedTask.id,selectedTask.revision);Store.stop(context,"高德实调结束");if(!originalKey.isEmpty()){Store.get(context).key=originalKey;Store.save(context);}return null;});
                if(locations!=null)locations.removeTestProvider("gps");
            } catch(Exception failure) { try{put("result","FAIL");put("cleanupFailure",safe(failure));status=Activity.RESULT_CANCELED;}catch(Exception ignored){} }
            try {
                put("checks",checks);
                String key=Store.get(context).key;
                String json=report.toString(2);if(!key.isEmpty())json=json.replace(key,"[REDACTED]");
                try(FileOutputStream out=new FileOutputStream(new File(context.getFilesDir(),"amap-integration.json"))){out.write(json.getBytes(StandardCharsets.UTF_8));}
            } catch(Exception failure) { status=Activity.RESULT_CANCELED; }
        }
        result.putString("result",report.optString("result","FAIL"));result.putInt("checks",checks);
        result.putString("failure",report.optString("failure",report.optString("cleanupFailure","")));
        finish(status,result);
    },"amap-live-check").start(); }
    void runChecks() throws Exception {
        put("date",java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString());put("api",Build.VERSION.SDK_INT);put("package",context.getPackageName());
        File input=new File(context.getFilesDir(),"amap-test-config.json");
        if(input.exists()){
            JSONObject config;
            try(FileInputStream stream=new FileInputStream(input)){config=new JSONObject(new String(stream.readAllBytes(),StandardCharsets.UTF_8));}
            io(()->{Store.State s=Store.get(context);s.key=config.getString("key");s.consent=config.optBoolean("consent");Store.save(context);return null;});
            if(!input.delete())throw new IOException("Private one-time configuration could not be removed");
        }
        check(!input.exists(),"Private one-time configuration must be removed");
        check(MapGateway.ready(context),"Configure an Android SDK Key and consent inside this emulator first");
        originalKey=io(()->Store.get(context).key);
        put("keyConfigured",true);
        activity=(MainActivity)startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(()->activity.loaded,20000,"App page did not load");
        String sha=activity.fingerprint();put("signingSha1",sha);
        check("cn.nearby.todo.demo".equals(context.getPackageName()),"Unexpected package");
        check("E0:13:51:89:7E:66:C0:BC:B8:C6:16:DA:88:72:50:11:3D:85:94:99".equals(sha),"Unexpected signing certificate");
        stage("live keyword search: Shanghai People's Square");
        MapGateway.Result keyword=search("人民广场","上海",null);
        put("keywordStatus",keyword.type);put("keywordCode",keyword.code);put("keywordDetail",keyword.detail);
        JSONArray found=new JSONArray();for(Place p:keyword.places)found.put(Store.placeJson(p));put("keywordPlaces",found);
        check("OK".equals(keyword.type)&&keyword.code==1000&&!keyword.places.isEmpty(),"Keyword search: "+keyword.detail);
        check(keyword.places.stream().allMatch(p->"GCJ02".equals(p.system)&&p.id.startsWith("amap-")&&!p.name.isEmpty()),"POI identity or coordinate provenance is invalid");
        stage("official GPS to GCJ02 conversion");
        Fix home=fix(31.2305,121.4720),converted=io(()->Coordinates.convert(context,home));
        check(converted!=null&&"GCJ02".equals(converted.system)&&validFix(converted,System.currentTimeMillis()),"Official conversion did not return a usable fix");
        double delta=distance(home.lat,home.lon,converted.lat,converted.lon);put("coordinateOffsetMetres",delta);
        check(delta>10&&delta<2000,"Unexpected GPS/GCJ02 offset in Shanghai");
        stage("manual nearby without category task or background session");
        io(()->{Store.stop(context,"手动附近查找准备");Store.State s=Store.get(context);s.cache.attemptedAt=0;s.cache.fetchedAt=0;s.cache.blocked=false;s.cache.error="";s.cache.result="STALE";s.realFix=home;s.gcjFix=converted;Store.save(context);return null;});
        await(()->!TrackingService.running,5000,"Prior session did not stop");
        check(!io(()->Store.hasCategory(Store.get(context))),"Manual fixture has no category task");
        io(()->{JSONObject action=new JSONObject();action.put("action","refreshNearby");activity.dispatch(action);return null;});
        await(()->io(()->Store.get(context).cache.fresh(System.currentTimeMillis())&&!Store.get(context).cache.inFlight),25000,"Manual nearby lookup without category task did not finish");
        int manualCount=io(()->(int)Store.get(context).places.stream().filter(p->p.category.equals("market")).count());
        check(manualCount>0&&manualCount<=5,"Manual nearby must return real stores");
        check(!TrackingService.running&&!io(()->Store.get(context).wanted),"Manual lookup leaves reminders paused");
        long attempt=io(()->Store.get(context).cache.attemptedAt);
        io(()->{JSONObject action=new JSONObject();action.put("action","refreshNearby");activity.dispatch(action);return null;});Thread.sleep(300);
        check(io(()->Store.get(context).cache.attemptedAt)==attempt,"Repeated manual refresh respects 30-second budget");
        put("manualNearbyWithoutCategory",true);put("manualCandidateCount",manualCount);
        stage("save an explicitly selected nearby POI as a fixed destination");
        List<Place> candidates=io(()->{Store.State s=Store.get(context);put("nearbyStatus",s.cache.result);put("nearbyDetail",s.cache.error);List<Place> list=new ArrayList<>();for(Place p:s.places)if("market".equals(p.category))list.add(p);return list;});
        JSONArray nearby=new JSONArray();for(Place p:candidates)nearby.put(Store.placeJson(p));put("nearbyPlaces",nearby);
        check(io(()->Store.get(context).cache.fresh(System.currentTimeMillis()))&&!candidates.isEmpty(),"Nearby candidates: "+report.optString("nearbyDetail"));
        check(candidates.size()<=5&&candidates.stream().allMatch(p->"GCJ02".equals(p.system)&&p.fetchedAt>0),"Nearby candidate provenance or count is invalid");
        Place target=candidates.get(0);
        io(()->{JSONObject t=new JSONObject();t.put("title","高德实调-选定门店");t.put("kind","fixed");t.put("place",Store.placeJson(target));Store.saveTask(context,t);selectedTask=Store.get(context).tasks.get(0);return null;});
        check(selectedTask.kind.equals("fixed")&&!selectedTask.placeId.equals(target.id),"Selected POI must be copied out of the discovery cache");
        long searchesBeforeMonitoring=MapGateway.searchRequests.get();
        io(()->{Store.get(context).key="";Store.get(context).cache.fetchedAt=0;Store.get(context).places.removeIf(p->p.category.equals("market"));Store.save(context);return null;});
        check(!MapGateway.ready(context),"Monitoring fixture must have no search Key");
        locations=context.getSystemService(LocationManager.class);
        locations.addTestProvider("gps",false,false,false,false,true,true,true,Criteria.POWER_LOW,Criteria.ACCURACY_FINE);
        locations.setTestProviderEnabled("gps",true);
        runOnMainSync(()->context.startForegroundService(new Intent(context,TrackingService.class)));
        await(()->TrackingService.running,10000,"Foreground location service did not start");
        Fix arrival=fix(target.lat-(converted.lat-home.lat),target.lon-(converted.lon-home.lon));
        Fix arrivalGcj=io(()->Coordinates.convert(context,arrival));
        double arrivalError=distance(arrivalGcj.lat,arrivalGcj.lon,target.lat,target.lon);put("arrivalDistanceMetres",arrivalError);
        check(arrivalError<100,"Simulated target inversion is not accurate enough");
        Fix outside=fix(arrival.lat+900/111195.0,arrival.lon);
        getUiAutomation().executeShellCommand("input keyevent KEYCODE_HOME").close();
        stage("background departure then arrival at a real AMap supermarket POI");
        for(int i=0;i<90;i++){gps(outside);Thread.sleep(500);}
        check(!notification(selectedTask.id),"Outside movement unexpectedly created a reminder");
        long until=SystemClock.elapsedRealtime()+35000;
        while(SystemClock.elapsedRealtime()<until&&!notification(selectedTask.id)){gps(arrival);Thread.sleep(500);}
        check(notification(selectedTask.id),"No background notification at the selected POI");
        await(()->AlarmSession.active&&!AlarmSession.preview&&AlarmSession.playing,6000,"Selected destination arrival did not start sustained alarm");
        put("sustainedSelectedStoreAlarm",true);
        check(io(()->Store.get(context).events.stream().filter(e->selectedTask.id.equals(e.optString("taskId"))&&"SUBMITTED".equals(e.optString("delivery"))).count())==1,"Expected one delivered event");
        check(MapGateway.searchRequests.get()==searchesBeforeMonitoring,"Background monitoring must not submit further searches");
        put("noSearchDuringMonitoring",true);put("selectedStoreArrivalNotification",true);put("notifiedPoi",Store.placeJson(target));
        Notifications.action(context,"complete",selectedTask.id,selectedTask.revision).send();
        await(()->io(()->"completed".equals(Store.find(Store.get(context),selectedTask.id).state))&&!notification(selectedTask.id),15000,"Notification completion failed");
        put("notificationCompletion",true);
        await(()->!AlarmSession.active&&!AlarmSession.playing,5000,"Completing category task did not stop alarm");
        stage("PASS: live AMap search, explicit selection and keyless destination monitoring");
    }
}
