package cn.nearby.todo.demo;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import android.util.Log;
import org.json.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Explicit opt-in test runner. Never compiled into the normal APK. Clears test-device app data. */
public final class MvpInstrumentation extends Instrumentation {
    Context context;LocationManager locations;MainActivity activity;int checks;boolean networkMock;
    interface Condition {boolean ready()throws Exception;}
    <T> T io(Callable<T> work)throws Exception{return AppJobs.IO.submit(work).get(15,TimeUnit.SECONDS);}
    void check(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
    void await(Condition condition,long timeout,String label)throws Exception{long until=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<until){if(condition.ready()){checks++;return;}Thread.sleep(100);}throw new AssertionError("timeout: "+label);}
    void stage(String message){Bundle b=new Bundle();b.putString("stage",message);sendStatus(0,b);}
    boolean activeNotification(String id){for(android.service.notification.StatusBarNotification n:context.getSystemService(NotificationManager.class).getActiveNotifications())if(id.equals(n.getTag()))return true;return false;}
    void little(DataOutputStream out,int value,int bytes)throws Exception{for(int i=0;i<bytes;i++)out.writeByte(value>>>(8*i));}
    File shortTone()throws Exception{
        File file=new File(context.getFilesDir(),"alarm-loop-test.wav");int samples=1600,size=samples*2;
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(file))){out.writeBytes("RIFF");little(out,36+size,4);out.writeBytes("WAVEfmt ");little(out,16,4);little(out,1,2);little(out,1,2);little(out,8000,4);little(out,16000,4);little(out,2,2);little(out,16,2);out.writeBytes("data");little(out,size,4);for(int i=0;i<samples;i++)little(out,(int)(1500*Math.sin(i*2*Math.PI*400/8000)),2);}return file;
    }
    String evaluate(String script)throws Exception{
        CountDownLatch latch=new CountDownLatch(1);String[] output={""};runOnMainSync(()->activity.web.evaluateJavascript(script,v->{output[0]=v;latch.countDown();}));
        if(!latch.await(10,TimeUnit.SECONDS))throw new AssertionError("JS callback timeout");return output[0];
    }
    void command(JSONObject payload)throws Exception{evaluate("NearbyNative.command("+JSONObject.quote(payload.toString())+")");}
    void gps(double metres)throws Exception{
        Location l=new Location("gps");l.setLatitude(31.2305+metres/111195.0);l.setLongitude(121.4720);l.setAccuracy(5);l.setTime(System.currentTimeMillis());l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());locations.setTestProviderLocation("gps",l);
    }
    Location sample(String provider,double metres,float accuracy,long age){
        Location l=new Location(provider);l.setLatitude(31.2305+metres/111195.0);l.setLongitude(121.4720);l.setAccuracy(accuracy);l.setTime(System.currentTimeMillis()-age);l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos()-age*1000000);return l;
    }
    JSONObject input(String title,Task old)throws Exception{
        JSONObject p=new JSONObject();p.put("name","受控 GPS 测试地点");p.put("address","模拟器受控位置，非实机经过");p.put("lat",31.2305);p.put("lon",121.4720);p.put("system","WGS84");
        JSONObject t=new JSONObject();t.put("title",title);t.put("kind","fixed");t.put("place",p);if(old!=null){t.put("id",old.id);t.put("revision",old.revision);}return t;
    }
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    @Override public void onStart(){new Thread(()->{
        Bundle result=new Bundle();int completion=Activity.RESULT_CANCELED;
        try{runTests();result.putString("result","PASS");result.putInt("checks",checks);completion=Activity.RESULT_OK;}
        catch(Throwable failure){result.putString("result","FAIL");result.putString("failure",Log.getStackTraceString(failure));}
        finally{
            // finish() can terminate this process; release the mock provider before calling it.
            if(locations!=null)try{locations.removeTestProvider("gps");}
            catch(Exception failure){result.putString("result","FAIL");result.putString("failure","GPS cleanup: "+Log.getStackTraceString(failure));completion=Activity.RESULT_CANCELED;}
            if(networkMock)try{locations.removeTestProvider("network");}
            catch(Exception failure){result.putString("result","FAIL");result.putString("failure","network cleanup: "+Log.getStackTraceString(failure));completion=Activity.RESULT_CANCELED;}
        }
        finish(completion,result);
    },"mvp-integration").start();}
    void runTests()throws Exception{
        context=getTargetContext();Notifications.channels(context);
        context.getSharedPreferences("nearby-alert",0).edit().clear().commit();
        check(Notifications.allowed(context),"test requires notification permission");
        stage("storage/version/notification identity");
        io(()->{Store.State s=Store.get(context);s.tasks.clear();s.places.clear();s.events.clear();s.key="";s.consent=false;s.wanted=false;s.cache.invalidate();Store.save(context);Notifications.cancelTasks(context);return null;});
        io(()->{Store.saveTask(context,input("存储测试",null));return null;});
        Task original=io(()->Store.get(context).tasks.get(0));
        original.lastAuto=System.currentTimeMillis()-1000;Visit visit=new Visit();visit.inside=1;visit.notified=true;visit.number=3;visit.lastSampleTime=123;original.visits.put(original.placeId,visit);
        io(()->{Store.save(context);Field f=Store.class.getDeclaredField("memory");f.setAccessible(true);f.set(null,null);return null;});
        Task restored=io(()->Store.find(Store.get(context),original.id));
        check(restored.lastAuto==original.lastAuto&&restored.visits.get(original.placeId).notified,"visit/cooldown persisted");
        check(restored.visits.get(original.placeId).lastSampleTime==123,"sample timestamp persisted");
        check(Store.active(restored)&&!Store.taskJson(restored).has("alertMode"),"new task is automatically active and uses shared settings");
        check(!io(()->Store.complete(context,restored.id,restored.revision+1)),"stale complete rejected");
        check(io(()->Store.complete(context,restored.id,restored.revision)),"valid complete");
        check(!io(()->Store.complete(context,restored.id,restored.revision)),"complete idempotent");
        check(io(()->Store.delete(context,restored.id,restored.revision)),"delete completed task");
        boolean rejected=io(()->{try{Store.saveTask(context,input("stale editor",restored));return false;}catch(IllegalArgumentException expected){return true;}});
        check(rejected,"stale editor cannot recreate deleted task");
        check(io(()->Store.get(context).tasks.isEmpty()),"deleted task stays deleted");
        io(()->{Store.State s=Store.get(context);s.key="private-test-marker";check(!Store.serialize(s,false).toString().contains("private-test-marker"),"secret absent from snapshot");s.key="";return null;});
        check(MapGateway.classify(1008).equals("AUTH"),"auth code");
        check(MapGateway.classify(1004).equals("QUOTA"),"quota code");
        check(MapGateway.classify(1806).equals("NETWORK"),"network code");
        Task aa=new Task(),bb=new Task();aa.id="Aa";bb.id="BB";aa.title="Aa";bb.title="BB";Place p=new Place();p.name="测试";
        check(aa.id.hashCode()==bb.id.hashCode(),"collision fixture");
        Notifications.post(context,aa,p,10);Notifications.post(context,bb,p,10);
        await(()->activeNotification("Aa")&&activeNotification("BB"),2000,"notification tags resist hash collision");
        check(!Notifications.action(context,"complete","Aa",1).equals(Notifications.action(context,"complete","Aa",2)),"pending intents include revision identity");
        Notifications.cancel(context,"Aa");await(()->!activeNotification("Aa")&&activeNotification("BB"),2000,"cancel one leaves other");
        Notifications.cancelTasks(context);

        stage("notification sound/vibration defaults and settings entry");
        NotificationManager notificationManager=context.getSystemService(NotificationManager.class);
        NotificationChannel taskChannel=notificationManager.getNotificationChannel(Notifications.TASKS);
        check(!taskChannel.shouldVibrate()&&taskChannel.getSound()==null,"notification itself does not double-play the alarm");
        check(AlarmSettings.sound(context)&&AlarmSettings.vibrate(context)&&AlarmSettings.DURATION==30000,"default is bounded 30-second sound and vibration");
        AlarmSettings.mode(context,"vibrate");check(!AlarmSettings.sound(context)&&AlarmSettings.vibrate(context),"vibration-only preference");
        AlarmSettings.mode(context,"sound");check(AlarmSettings.sound(context)&&!AlarmSettings.vibrate(context),"sound-only preference");AlarmSettings.mode(context,"both");
        JSONObject legacyRow=Store.taskJson(original);
        legacyRow.put("reminderEnabled",false);legacyRow.put("alertMode","notification");
        Task legacy=Store.taskParse(legacyRow);
        check(Store.active(legacy)&&!Store.taskJson(legacy).has("reminderEnabled"),"legacy disabled tasks become active");
        AlarmSettings.mode(context,"both");
        File clip=shortTone();AlarmSettings.sound(context,android.net.Uri.fromFile(clip),"短音频循环测试");
        check(AlarmSettings.uri(context).equals(android.net.Uri.fromFile(clip)),"custom sound preference persists");
        check(notificationManager.getNotificationChannel(Notifications.SERVICE).getImportance()==NotificationManager.IMPORTANCE_LOW,"ongoing location channel stays low importance");
        Intent channelSettings=Notifications.settings(context);
        check(Notifications.TASKS.equals(channelSettings.getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID)),"settings opens exact reminder channel");
        check(channelSettings.resolveActivity(context.getPackageManager())!=null,"system channel settings resolves");

        stage("foreground one-shot location without Key");
        io(()->{Store.State s=Store.get(context);s.tasks.clear();s.events.clear();s.realFix=null;s.gcjFix=null;s.wanted=false;Store.save(context);return null;});
        locations=context.getSystemService(LocationManager.class);
        locations.addTestProvider("gps",false,false,false,false,true,true,true,Criteria.POWER_LOW,Criteria.ACCURACY_FINE);
        locations.setTestProviderEnabled("gps",true);
        locations.addTestProvider("network",false,false,false,false,true,true,true,Criteria.POWER_LOW,Criteria.ACCURACY_FINE);networkMock=true;
        locations.setTestProviderEnabled("network",true);
        locations.setTestProviderLocation("gps",sample("gps",900,300,0));
        locations.setTestProviderLocation("network",sample("network",900,300,0));
        check(LocationProbe.fromLocation(sample("gps",900,5,180000))==null,"old elapsed-time fix rejected");
        check(LocationProbe.fromLocation(sample("network",900,300,0))==null,"inaccurate network fix rejected");
        check(LocationProbe.fromLocation(sample("network",900,30,0))!=null,"accurate live network fix usable");
        long now=System.currentTimeMillis();Fix cached=new Fix();cached.domain="real";cached.lat=31.2305;cached.lon=121.472;cached.time=now-1000;cached.accuracy=30;
        check(LocationProbe.reusable(cached,now),"recent accurate fix reusable");
        cached.time=now-31000;check(!LocationProbe.reusable(cached,now),"31-second cache rejected");
        cached.time=now;cached.accuracy=51;check(!LocationProbe.reusable(cached,now),"cache less accurate than 50 metres rejected");
        cached.accuracy=30;cached.time=now+1000;check(!LocationProbe.reusable(cached,now),"future cache rejected");
        activity=(MainActivity)startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(()->activity.loaded,15000,"page load");
        JSONObject noKeyRefresh=new JSONObject();noKeyRefresh.put("action","refreshNearby");command(noKeyRefresh);
        await(()->io(()->Store.get(context).cache.error.contains("Key")),5000,"manual nearby with no Key explains configuration requirement");
        check(!TrackingService.running,"manual discovery does not start a background session");
        check(evaluate("!!document.querySelector('#editor #pickMap')").equals("true"),"new tasks use the map picker");
        check(evaluate("!!document.querySelector('#home #reminderSettings')&&!document.querySelector('#profile #notificationSettings')&&!document.getElementById('taskReminderEnabled')").equals("true"),"reminder settings have one home entry");
        evaluate("document.getElementById('reminderSettings').click()");
        check(evaluate("!document.getElementById('tonePage').hidden&&!!document.querySelector('#tonePage #pickAudio')").equals("true"),"settings include custom audio");
        evaluate("document.getElementById('soundEnabled').checked=false;document.getElementById('soundEnabled').onchange()");
        await(()->AlarmSettings.mode(context).equals("vibrate"),5000,"shared sound switch");
        evaluate("document.getElementById('vibrationEnabled').checked=false;document.getElementById('vibrationEnabled').onchange()");
        await(()->AlarmSettings.mode(context).equals("notification"),5000,"shared vibration switch");
        evaluate("document.getElementById('toneBack').click()");
        AlarmSettings.mode(context,"both");
        selectedShopChecks();
        stage("custom short audio loops, stop button, global pause and 30-second cutoff");
        runOnMainSync(()->Notifications.preview(activity));
        await(()->AlarmSession.active&&AlarmSession.preview&&AlarmSession.playing,6000,"foreground alarm preview starts audio");
        Thread.sleep(1500);check(AlarmSession.active&&AlarmSession.playing,"0.2-second custom clip keeps looping");
        await(()->evaluate("document.getElementById('stopAlarm').hidden").equals("false"),3000,"visible stop control while alarming");
        Notifications.action(context,"stopAlarm","",0).send();
        await(()->!AlarmSession.active&&!PreviewAlarmService.running,5000,"stop action releases preview service");
        check(!AlarmSession.playing&&!AlarmSession.vibrationRequested,"stop releases sound and vibration");
        check(io(()->Store.get(context).tasks.isEmpty()),"preview does not create or complete a task");
        runOnMainSync(()->Notifications.preview(activity));await(()->AlarmSession.active,5000,"second preview starts");
        io(()->{Store.stop(context,"测试全局暂停");return null;});await(()->!AlarmSession.active&&!PreviewAlarmService.running,5000,"global pause stops current alarm");
        long alarmStarted=SystemClock.elapsedRealtime();runOnMainSync(()->Notifications.preview(activity));await(()->AlarmSession.active&&AlarmSession.playing,6000,"timed alarm starts");
        await(()->!AlarmSession.active&&!PreviewAlarmService.running,35000,"alarm automatically stops after 30 seconds");
        check(SystemClock.elapsedRealtime()-alarmStarted>=29000,"auto-stop did not reduce alarm to a short beep");
        check(io(()->Store.get(context).tasks.isEmpty()),"alarm auto-stop leaves task data untouched");
        evaluate("document.getElementById('newTask').click();command('current')");
        await(()->evaluate("document.getElementById('current').disabled").equals("true"),5000,"current-location button shows pending");
        for(int i=0;i<5;i++){locations.setTestProviderLocation("network",sample("network",900,300,0));Thread.sleep(300);}
        await(()->evaluate("document.getElementById('currentState').textContent").contains("150"),5000,"poor-accuracy explanation visible");
        check(evaluate("selected===null").equals("true"),"inaccurate location cannot be selected");
        for(int i=0;i<10&&io(()->Store.get(context).realFix==null);i++){locations.setTestProviderLocation("network",sample("network",900,5,0));Thread.sleep(300);}
        await(()->!evaluate("selected!==null").equals("false"),10000,"current-place result");
        check(!TrackingService.running,"one-shot does not start reminders");
        check(evaluate("selected.system").contains("WGS84"),"current-place coordinate provenance");
        check(!io(()->Store.get(context).key.length()>0),"no Key needed");
        long selectedTime=io(()->Store.get(context).realFix.time);
        evaluate("selected=null;command('current')");
        await(()->evaluate("selected!==null").equals("true"),2000,"recent selection reuses cache without new sample");
        check(io(()->Store.get(context).realFix.time)==selectedTime,"cache keeps original sample time");
        check(evaluate("document.getElementById('current').disabled").equals("false"),"current-location button restored");
        stage("forced fresh location bypasses both app and provider caches");
        evaluate("selected=null;command('current',{fresh:true})");
        await(()->evaluate("document.getElementById('current').disabled").equals("true"),5000,"fresh request starts pending even with recent cache");
        Thread.sleep(300);
        check(evaluate("selected===null").equals("true"),"previous provider result cannot finish a fresh request");
        check(io(()->Store.get(context).realFix==null),"fresh request clears app location cache");
        for(int i=0;i<10&&io(()->Store.get(context).realFix==null);i++){locations.setTestProviderLocation("network",sample("network",900,5,0));Thread.sleep(300);}
        await(()->evaluate("selected!==null").equals("true"),5000,"fresh request accepts a newly sampled location");
        check(io(()->Store.get(context).realFix.time)>selectedTime,"fresh request retains new sample timestamp");
        stage("one-shot cancellation and timeout recover the UI");
        io(()->{Store.get(context).realFix=null;return null;});
        // Android may retain a newer provider cache when an older test sample is injected.
        locations.setTestProviderLocation("gps",sample("gps",900,300,0));
        locations.setTestProviderLocation("network",sample("network",900,300,0));Thread.sleep(300);
        int[] cancelledCallbacks={0};
        runOnMainSync(()->{LocationProbe cancelled=new LocationProbe(context);cancelled.start(f->cancelledCallbacks[0]++);cancelled.cancel();cancelled.onLocationChanged(sample("network",900,5,0));});
        check(cancelledCallbacks[0]==0,"cancelled request cannot deliver late result");
        evaluate("selected=null;command('current')");
        await(()->evaluate("document.getElementById('current').disabled").equals("true"),5000,"timeout request starts pending");
        await(()->evaluate("document.getElementById('current').disabled").equals("false"),35000,"timeout restores current-location button");
        check(evaluate("document.getElementById('currentState').textContent").contains("超时"),"timeout reason stays visible");
        check(evaluate("selected===null").equals("true"),"timeout does not invent a location");
        evaluate("document.getElementById('editor').hidden=true;document.getElementById('home').hidden=false");
        JSONObject destination=input("已选门店后台测试",null);
        io(()->{Store.State s=Store.get(context);s.consent=true;s.key="";s.realFix=null;s.gcjFix=null;Store.save(context);return null;});
        Fix origin=LocationProbe.fromLocation(sample("gps",0,5,0));Fix gcjDestination=Coordinates.convert(context,origin);
        check(gcjDestination!=null&&!MapGateway.ready(context),"official coordinate tool works without a search Key");
        check(distance(origin.lat,origin.lon,gcjDestination.lat,gcjDestination.lon)>10,"official tool actually converts mainland GPS coordinates");
        destination.getJSONObject("place").put("lat",gcjDestination.lat).put("lon",gcjDestination.lon).put("system","GCJ02");
        long searchesBeforeMonitoring=MapGateway.searchRequests.get();
        JSONObject create=new JSONObject();create.put("action","saveTask");create.put("task",destination);command(create);
        await(()->io(()->Store.get(context).tasks.size())==1,5000,"bridge-created task");
        Task task=io(()->Store.get(context).tasks.get(0));String id=task.id;
        check(io(()->activity.snapshot().optJSONArray("tasks").optJSONObject(0).isNull("distanceMetres")),"no valid fix cannot claim an actual distance");
        await(()->evaluate("document.querySelector('.task .distance').textContent").contains("等待有效定位"),5000,"missing location displays distance placeholder");

        stage("actual LocationManager -> foreground service -> background notification");
        JSONObject start=new JSONObject();start.put("action","tracking");start.put("enabled",true);command(start);
        await(()->TrackingService.running&&io(()->Store.get(context).wanted),5000,"foreground service");
        long networkStarted=SystemClock.elapsedRealtime();
        for(int i=0;i<10&&io(()->Store.get(context).realFix==null);i++){locations.setTestProviderLocation("network",sample("network",900,5,0));Thread.sleep(300);}
        await(()->io(()->Store.get(context).realFix!=null),5000,"network-only startup succeeds before GPS");
        check(SystemClock.elapsedRealtime()-networkStarted<10000,"network startup does not wait two minutes");
        check(Math.abs(io(()->activity.snapshot().optJSONArray("tasks").optJSONObject(0).optDouble("distanceMetres"))-900)<10,"native snapshot compares selected GCJ02 target with converted system position");
        await(()->evaluate("document.querySelector('.task .tag').textContent").contains("进入 300 米范围提醒"),5000,"arrival radius is explicitly labeled as a rule");
        await(()->evaluate("document.querySelector('.task .distance').textContent").contains("900"),5000,"task card shows actual distance separately from radius");
        check(!activeNotification(id),"outside quiet");
        getUiAutomation().executeShellCommand("input keyevent KEYCODE_HOME").close();
        Thread.sleep(20500);gps(50);
        await(()->activeNotification(id),10000,"background arrival notification");
        await(()->AlarmSession.active&&!AlarmSession.preview&&AlarmSession.playing,6000,"background arrival starts sustained alarm in location service");
        long alarmGeneration=AlarmSession.generation;
        check(io(()->Store.find(Store.get(context),id).lastAuto)>0,"automatic time persisted");
        check(io(()->Store.get(context).events.stream().anyMatch(e->e.optString("delivery").equals("SUBMITTED"))),"delivery submitted");
        io(()->{Fix raw=new Fix();raw.domain="real";raw.lat=31.2305;raw.lon=121.4720;raw.accuracy=5;raw.time=System.currentTimeMillis();Store.acceptFix(context,raw,null);return null;});
        check(io(()->Store.get(context).events.size())==1,"same visit creates one event");
        check(AlarmSession.generation==alarmGeneration,"same visit does not restart alarm duration");
        check(MapGateway.searchRequests.get()==searchesBeforeMonitoring,"location updates, distance and background arrival submit no POI searches");
        check(io(()->{long latest=Store.get(context).realFix.time;Fix older=new Fix();older.domain="real";older.lat=31.25;older.lon=121.4720;older.accuracy=5;older.time=latest-1;Store.acceptFix(context,older,null);return Store.get(context).realFix.time==latest;}),"out-of-order source cannot rewind latest position");
        check(io(()->Store.find(Store.get(context),id).state.equals("completed")),"arrival auto-completes task");
        check(io(()->!Store.get(context).wanted),"last task stops tracking during alarm");
        Notifications.action(context,"stopAlarm",id,task.revision).send();
        await(()->!AlarmSession.active&&!TrackingService.running,6000,"last alarm releases service");
        check(activeNotification(id),"arrival notification survives idle shutdown");
        // Start a separate active fixture for edit and manual-completion tests.
        io(()->{Store.delete(context,id,task.revision);Store.saveTask(context,input("编辑测试",null));return null;});
        runOnMainSync(()->activity.syncReminders(false));
        await(()->TrackingService.running,6000,"new task resumes monitoring");
        String editedId=io(()->Store.get(context).tasks.get(0).id);
        PendingIntent oldButton=Notifications.action(context,"complete",editedId,task.revision);
        io(()->{Store.saveTask(context,input("已编辑的后台测试",Store.find(Store.get(context),editedId)));return null;});
        Task edited=io(()->Store.find(Store.get(context),editedId));
        await(()->!AlarmSession.active,5000,"edited task is quiet");
        Notifications.post(context,edited,io(()->Store.findPlace(Store.get(context),edited.placeId)),50);
        TrackingService.ring(edited);await(()->AlarmSession.active&&AlarmSession.revision==edited.revision,5000,"edited task alarm has new revision");
        Notifications.action(context,"stopAlarm",editedId,task.revision).send();Thread.sleep(300);
        check(AlarmSession.active&&AlarmSession.revision==edited.revision,"old stop action cannot stop a new revision alarm");
        oldButton.send();Thread.sleep(500);
        check(io(()->Store.find(Store.get(context),editedId).state.equals("active")),"old action cannot complete changed task");
        check(activeNotification(editedId),"old action cannot cancel new notification");
        Notifications.action(context,"stopAlarm",editedId,edited.revision).send();await(()->!AlarmSession.active,5000,"stop current alarm action");
        check(io(()->Store.find(Store.get(context),editedId).state.equals("active"))&&TrackingService.running,"stopping alarm preserves task and location session");
        stage("real alarm dispatch follows shared settings for an existing task");
        for(String mode:new String[]{"vibrate","sound","notification","both"}){
            AlarmSettings.mode(context,mode);
            Task configured=io(()->Store.find(Store.get(context),editedId));
            Notifications.post(context,configured,io(()->Store.findPlace(Store.get(context),configured.placeId)),50);
            TrackingService.ring(configured);
            if(mode.equals("notification")){
                Thread.sleep(500);check(!AlarmSession.active&&activeNotification(editedId),"notification-only does not start sound or vibration");
            }else{
                await(()->AlarmSession.active&&AlarmSession.playing==AlarmSettings.sound(mode)&&AlarmSession.vibrationRequested==AlarmSettings.vibrate(mode),6000,"actual outputs match shared mode: "+mode);
                Notifications.action(context,"stopAlarm",editedId,configured.revision).send();await(()->!AlarmSession.active,5000,"stop current alarm: "+mode);
            }
            check(TrackingService.running&&io(()->Store.find(Store.get(context),editedId).state.equals("active")),"location monitoring stays active: "+mode);
        }
        AlarmSettings.mode(context,"both");
        Task finalTask=io(()->Store.find(Store.get(context),editedId));
        TrackingService.ring(finalTask);await(()->AlarmSession.active,5000,"alarm can start for complete-action verification");
        Notifications.action(context,"complete",editedId,finalTask.revision).send();
        await(()->io(()->Store.find(Store.get(context),editedId).state.equals("completed"))&&!activeNotification(editedId),15000,"notification complete");
        await(()->!TrackingService.running&&!io(()->Store.get(context).wanted),5000,"idle service stops");
        check(!AlarmSession.active&&!AlarmSession.playing,"completing task stops sustained alarm");

        stage("global pause discards late work");
        io(()->{Store.State s=Store.get(context);s.wanted=true;long token=s.cache.begin(System.currentTimeMillis());Store.stop(context,"测试暂停");check(!s.cache.accepts(token),"paused generation invalidated");return null;});
        check(!io(()->Store.get(context).wanted),"pause persisted");
        check(io(()->Store.get(context).tasks.size())==1,"pause preserves task");
        stage("PASS "+checks+" Android integration checks");
    }
    void selectedShopChecks()throws Exception{
        stage("explicit nearby selection, fixed target persistence and legacy task migration");
        io(()->{Store.State s=Store.get(context);s.key="private-test-marker";s.consent=true;s.cache.result="OK";s.cache.fetchedAt=System.currentTimeMillis();
            for(int i=1;i<=2;i++){Place p=new Place();p.id="controlled-shop-"+i;p.name="受控测试门店"+i;p.address="模拟器虚构测试地点";p.lat=31.2305+i*.001;p.lon=121.472;p.system="GCJ02";p.domain="real";p.category="market";p.fetchedAt=s.cache.fetchedAt;s.places.add(p);}Store.save(context);return null;});
        await(()->evaluate("state.places.filter(p=>p.category==='market').length===2").equals("true"),5000,"picker receives candidate stores");
        evaluate("editor();document.getElementById('title').value='买牛奶';document.getElementById('nearbyPanel').hidden=false");
        check(evaluate("selected===null").equals("true"),"opening nearby stores does not silently pick the first one");
        evaluate("document.querySelector('[data-nearby=\"controlled-shop-2\"]').click();document.getElementById('save').click()");
        await(()->io(()->Store.get(context).tasks.size())==1,5000,"selected store creates one task");
        Task selectedTask=io(()->Store.get(context).tasks.get(0));Place target=io(()->Store.findPlace(Store.get(context),selectedTask.placeId));
        check(selectedTask.kind.equals("fixed")&&target.name.equals("受控测试门店2")&&target.category.isEmpty(),"user choice becomes an independent fixed destination");
        check(!selectedTask.placeId.equals("controlled-shop-2"),"saved destination is detached from discovery cache identity");
        io(()->{Store.State s=Store.get(context);s.places.removeIf(p->p.category.equals("market"));s.cache.fetchedAt=0;Store.save(context);Field f=Store.class.getDeclaredField("memory");f.setAccessible(true);f.set(null,null);return null;});
        check(io(()->Store.findPlace(Store.get(context),selectedTask.placeId).name.equals(target.name)),"candidate refresh, expiry and reload cannot retarget saved task");
        io(()->{Store.delete(context,selectedTask.id,selectedTask.revision);return null;});
        JSONObject category=new JSONObject();category.put("kind","category");category.put("title","不再创建任意门店任务");
        check(io(()->{try{Store.saveTask(context,category);return false;}catch(IllegalArgumentException expected){return true;}}),"backend rejects new roaming category tasks");
        Task old=new Task();old.id="legacy-nearby-task";old.domain="real";old.kind="category";old.title="旧版买牛奶";old.lastAuto=1234;
        io(()->{Store.get(context).tasks.add(old);Store.save(context);return null;});
        check(!Store.active(old)&&!io(()->Store.hasActive(Store.get(context))),"old category task is retained but not monitored");
        await(()->evaluate("state.tasks.some(t=>t.id==='legacy-nearby-task'&&t.needsPlaceSelection)").equals("true"),5000,"legacy task explicitly asks user to select a store");
        evaluate("openTask('legacy-nearby-task')");
        check(evaluate("selected===null&&!document.getElementById('migrationHint').hidden&&document.getElementById('title').value==='旧版买牛奶'").equals("true"),"migration keeps title and never auto-picks a place");
        evaluate("selected="+Store.placeJson(target)+";updateRule();document.getElementById('save').click()");
        await(()->io(()->Store.find(Store.get(context),old.id).kind.equals("fixed")),5000,"explicit selection migrates the old task");
        Task migrated=io(()->Store.find(Store.get(context),old.id));
        check(migrated.title.equals(old.title)&&migrated.lastAuto==1234&&migrated.revision==old.revision+1,"migration preserves identity and cooldown");
        long before=MapGateway.searchRequests.get(),attempt=io(()->Store.get(context).cache.attemptedAt);
        io(()->{NearbyPlaces.refresh(context,false);return null;});
        check(MapGateway.searchRequests.get()==before&&io(()->Store.get(context).cache.attemptedAt)==attempt,"automatic discovery entry is disabled without submitting a search");
        io(()->{Store.delete(context,migrated.id,migrated.revision);Store.State s=Store.get(context);s.key="";s.consent=false;s.cache.fetchedAt=0;s.cache.result="NOT_CONFIGURED";Store.save(context);return null;});
        check(Coordinates.convert(context,LocationProbe.fromLocation(sample("gps",0,5,0)))==null,"coordinate tool respects withdrawn SDK consent");
        evaluate("document.getElementById('editor').hidden=true;document.getElementById('home').hidden=false");
    }
}
