package cn.nearby.todo.demo;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.net.Uri;
import android.media.RingtoneManager;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import android.view.WindowInsets;
import android.widget.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static cn.nearby.todo.demo.RuleEngine.*;

public class MainActivity extends Activity {
    WebView web;boolean loaded,destroyed;String pendingAction="",openTask="";
    final Handler main=new Handler(Looper.getMainLooper());
    final TonePreview tonePreview=new TonePreview(this,this::push);
    LocationProbe probe;volatile boolean nearbyLocating;
    final BroadcastReceiver changed=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(AlarmSession.active&&tonePreview.active)tonePreview.stop();push();}};
    final Runnable heartbeat=new Runnable(){public void run(){push();main.postDelayed(this,3000);}};
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Notifications.channels(this);
        getWindow().setStatusBarColor(0xffcceaff);getWindow().setNavigationBarColor(Color.WHITE);
        web=new WebView(this);web.setBackgroundColor(0xfff5f8fc);
        web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0);
        web.addJavascriptInterface(new Bridge(),"NearbyNative");
        web.setWebViewClient(new WebViewClient(){
            @Override public void onPageFinished(WebView v,String url){loaded=true;push();showRequestedTask();}
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){String url=request.getUrl().toString();if(url.startsWith("file:///android_asset/"))return false;if(url.startsWith("https://lbs.amap.com/"))try{startActivity(new Intent(Intent.ACTION_VIEW,request.getUrl()));}catch(Exception ignored){}return true;}
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onJsConfirm(WebView v,String url,String message,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(message).setPositiveButton("确定",(d,w)->result.confirm()).setNegativeButton("取消",(d,w)->result.cancel()).setOnCancelListener(d->result.cancel()).show();return true;}
        });
        FrameLayout root=new FrameLayout(this);android.graphics.drawable.GradientDrawable barsBackground=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xffcceaff,Color.WHITE});
        root.setBackground(barsBackground);
        root.addView(web,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});}
        if(Build.VERSION.SDK_INT>=33)registerReceiver(changed,new IntentFilter(Store.CHANGED),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changed,new IntentFilter(Store.CHANGED));
        openTask=getIntent().getStringExtra("taskId");web.loadUrl("file:///android_asset/app.html");
    }
    @Override protected void onResume(){super.onResume();AlarmActivity.resumed(this);main.removeCallbacks(heartbeat);main.post(heartbeat);AppJobs.run(()->{Store.deliver(this);main.post(()->syncReminders(false));});}
    void syncReminders(boolean prompt){
        AppJobs.run(()->{boolean enabled=Store.hasActive(Store.get(this));if(!enabled){Store.stopIfIdle(this);return;}
            main.post(()->{if(destroyed)return;if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED&&Notifications.allowed(this)){if(!TrackingService.running)proceed("tracking");}else if(prompt)authorize("tracking");push();});});
    }
    @Override protected void onPause(){AlarmActivity.paused(this);tonePreview.stop();main.removeCallbacks(heartbeat);if(probe!=null){probe.cancel();probe=null;}nearbyLocating=false;super.onPause();}
    @Override protected void onDestroy(){destroyed=true;tonePreview.stop();main.removeCallbacksAndMessages(null);unregisterReceiver(changed);web.removeJavascriptInterface("NearbyNative");web.destroy();super.onDestroy();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);openTask=intent.getStringExtra("taskId");showRequestedTask();}
    void showRequestedTask(){if(loaded&&openTask!=null&&!openTask.isEmpty()){String id=openTask;openTask="";js("window.openTask("+JSONObject.quote(id)+")");}}
    @Override public void onBackPressed(){if(loaded)web.evaluateJavascript("window.appBack()",result->{if("false".equals(result))MainActivity.super.onBackPressed();});else super.onBackPressed();}
    void js(String script){main.post(()->{if(loaded&&!destroyed)web.evaluateJavascript(script,null);});}
    void message(String text){js("window.showMessage("+JSONObject.quote(text)+")");}
    void push(){if(!destroyed)AppJobs.run(()->{try{js("window.receiveNative("+snapshot()+")");}catch(Exception failure){message("本地数据读取失败，原数据已保留");}});}
    JSONObject snapshot(){
        synchronized(Store.class){
            Store.State s=Store.get(this);long now=System.currentTimeMillis();JSONObject o=Store.serialize(s,false);
            JSONArray tasks=o.optJSONArray("tasks");
            for(int i=0;i<s.tasks.size();i++){
                Task task=s.tasks.get(i);Place target=task.kind.equals("fixed")?Store.findPlace(s,task.placeId):null;
                Double metres=TaskDistance.metres(target,s.realFix,s.gcjFix,now);
                JSONObject view=tasks.optJSONObject(i);Store.put(view,"distanceMetres",metres==null?JSONObject.NULL:metres);
                Store.put(view,"needsPlaceSelection",task.kind.equals("category")&&task.state.equals("active"));
                Fix used=target!=null&&target.system.equals("GCJ02")?s.gcjFix:s.realFix;
                Store.put(view,"distanceLabel",TaskDistance.kilometres(metres));
                Store.put(view,"distanceFixTime",metres==null?0:used.time);
            }
            boolean location=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED, notifications=Notifications.allowed(this);
            boolean desired=Store.hasActive(s);String session=!desired?"OFF":(!location||!notifications)?"WAIT_PERMISSION":!TrackingService.running?"WAIT_LOCATION":!validFix(s.realFix,now)?"WAIT_LOCATION":"RUNNING";
            String map=!MapGateway.ready(this)?"NOT_CONFIGURED":!s.cache.fresh(now)?"STALE":s.cache.result.equals("EMPTY")?"EMPTY":s.cache.result.equals("OK")?"READY":"ERROR";
            if(MapGateway.ready(this)&&!s.cache.error.isEmpty()&&!s.cache.result.equals("OK")&&!s.cache.result.equals("EMPTY"))map="ERROR";
            if(MapGateway.ready(this)&&s.cache.result.equals("WAIT_LOCATION"))map="WAIT_LOCATION";
            if(MapGateway.ready(this)&&s.cache.fresh(now)&&validFix(s.realFix,now)&&distance(s.realFix.lat,s.realFix.lon,s.cache.centerLat,s.cache.centerLon)>1000&&map.equals("READY"))map="STALE";
            if(nearbyLocating||s.cache.inFlight)map="LOADING";
            String reason=s.reason;
            if(s.wanted&&(!location||!notifications))reason=!location&&!notifications?"缺少精确位置和通知权限，待办仍可管理":!location?"缺少精确位置权限，待办仍可管理":"任务通知不可用，请到系统设置中开启";
            else if(s.wanted&&!TrackingService.running)reason="位置会话已停止，请重新开启";
            JSONArray places=o.optJSONArray("places");
            if(places!=null)for(int i=0;i<s.places.size()&&i<places.length();i++){Double metres=TaskDistance.metres(s.places.get(i),s.realFix,s.gcjFix,now);Store.put(places.optJSONObject(i),"distanceMetres",metres==null?JSONObject.NULL:metres);}
            Store.put(o,"sessionStatus",session);Store.put(o,"mapStatus",map);Store.put(o,"mapError",s.cache.error);Store.put(o,"tracking",TrackingService.running);Store.put(o,"locationPermission",location);Store.put(o,"notifications",notifications);
            Store.put(o,"wanted",desired);
            Store.put(o,"nearbyBusy",nearbyLocating||s.cache.inFlight);Store.put(o,"nearbyRetryAfterSeconds",(s.cache.retryAfter(now,true)+999)/1000);Store.put(o,"alert",Notifications.preferences(this));
            Store.put(o,"nearbyHasMore",NearbyPlaces.hasMore(this));
            Store.put(o,"alarm",AlarmSession.snapshot());
            Store.put(o,"tonePreview",tonePreview.snapshot());
            Store.put(o,"backgroundLocation",Build.VERSION.SDK_INT<29||checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED);
            Store.put(o,"batteryUnrestricted",getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()));
            Store.put(o,"vivoBackgroundSettings",BatterySettings.vivo());
            Store.put(o,"mapSearchRequests",MapGateway.searchRequests.get());
            Store.put(o,"reason",reason);Store.put(o,"lastFixTime",s.realFix==null?0:s.realFix.time);Store.put(o,"accuracy",s.realFix==null?0:s.realFix.accuracy);Store.put(o,"packageName",getPackageName());Store.put(o,"sha1",fingerprint());Store.put(o,"nativeApp",true);
            return o;
        }
    }
    class Bridge {
        @JavascriptInterface public void showKeyboard(){
            main.post(()->{
                if(!destroyed && web.hasWindowFocus() && web.hasFocus())TextKeyboard.show(web);
            });
        }
        @JavascriptInterface public String snapshot(){try{return AppJobs.IO.submit(()->MainActivity.this.snapshot().toString()).get(5,TimeUnit.SECONDS);}catch(Exception failure){return "{}";}}
        @JavascriptInterface public void command(String json){
            // Stop must remain responsive even while a map search occupies the state queue.
            try{String quick=new JSONObject(json).optString("action");if("stopAlarm".equals(quick)||"stopTonePreview".equals(quick)){main.post(()->{if("stopAlarm".equals(quick))AlarmSession.stop();else tonePreview.stop();js("window.commandDone("+JSONObject.quote(quick)+",true)");push();});return;}}catch(JSONException ignored){}
            AppJobs.run(()->{String action="";boolean ok=false;try{JSONObject input=new JSONObject(json);action=input.optString("action");dispatch(input);ok=true;}catch(Exception failure){message(failure instanceof IllegalArgumentException?failure.getMessage():"操作失败，请检查输入、授权或存储空间");}js("window.commandDone("+JSONObject.quote(action)+","+ok+")");push();});}
    }
    void authorize(String operation){
        List<String> permissions=new ArrayList<>();
        if(!operation.equals("notificationTest")&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);}
        if((operation.equals("tracking")||operation.equals("notificationTest"))&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!permissions.isEmpty()){pendingAction=operation;requestPermissions(permissions.toArray(new String[0]),10);return;}
        proceed(operation);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);String operation=pendingAction;pendingAction="";
        boolean location=operation.equals("notificationTest")||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        boolean notification=!(operation.equals("tracking")||operation.equals("notificationTest"))||Notifications.allowed(this);
        if(location&&notification)proceed(operation);
        else message(operation.equals("notificationTest")?"请在系统设置中开启待办通知。若系统不再询问，请到系统权限中打开":"需要精确位置及所需通知授权，待办仍可管理。若系统不再询问，请到系统权限中打开");push();
    }
    void proceed(String operation){
        if(operation.equals("notificationTest")){try{Notifications.preview(this);message("开始闹钟提醒测试，持续最多 30 秒，可提前停止");}catch(RuntimeException failure){message("请先开启待办通知，或重新打开应用后测试");}return;}
        if(operation.equals("nearby")){
            if(probe!=null)probe.cancel();final LocationProbe request=new LocationProbe(this);probe=request;nearbyLocating=true;push();
            request.start(fix->{nearbyLocating=false;AppJobs.run(()->{
                Store.State s=Store.get(this);
                if(fix==null){s.cache.result="WAIT_LOCATION";s.cache.error=request.detail;Store.save(this);message(request.detail);push();return;}
                Fix gcj=Coordinates.convert(this,fix);
                if(s.realFix==null||fix.time>s.realFix.time){if(TrackingService.running&&s.wanted)Store.acceptFix(this,fix,gcj);else{s.realFix=fix;s.gcjFix=gcj;}}
                if(s.gcjFix==null&&s.realFix!=null)s.gcjFix=Coordinates.convert(this,s.realFix);
                message(NearbyPlaces.refresh(this,true));push();
            });},text->{message(text);push();});return;
        }
        if(operation.equals("tracking")){
            if(!Notifications.allowed(this)){message("任务通知被关闭，请到系统设置中开启");return;}
            try{startForegroundService(new Intent(this,TrackingService.class));}catch(RuntimeException failure){message("位置会话启动失败，请检查授权");}
        }
    }
    void dispatch(JSONObject input)throws Exception {
        String action=input.optString("action");Store.State s=Store.get(this);
        if(action.equals("saveTask")){Store.saveTask(this,input.getJSONObject("task"));main.post(()->syncReminders(true));message("待办已保存");return;}
        if(action.equals("reminderPermissions")){main.post(()->syncReminders(true));return;}
        if(action.equals("taskAction")){
            String id=input.optString("id"), operation=input.optString("op");long revision=input.optLong("revision",-1);
            boolean changed=operation.equals("complete")?Store.complete(this,id,revision):operation.equals("delete")&&Store.delete(this,id,revision);
            if(!changed)message("任务已变化，请刷新后操作");return;
        }
        if(action.equals("tracking")){
            if(!input.optBoolean("enabled"))Store.stop(this,"位置提醒已暂停");
            else if(!Store.hasActive(s))message("请先选定具体地点并保存待办；旧版附近待办需编辑选店");
            else main.post(()->authorize("tracking"));return;
        }
        if(action.equals("settings")){main.post(()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));return;}
        if(action.equals("fullScreenSettings")&&Build.VERSION.SDK_INT>=34){
            main.post(()->{
                try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));}
                catch(ActivityNotFoundException unavailable){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
            });
            return;
        }
        if(action.equals("notificationSettings")){main.post(()->{try{startActivity(Notifications.settings(this));}catch(ActivityNotFoundException unavailable){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}});return;}
        if(action.equals("testNotification")){
            int delay=input.optInt("delaySeconds",0);
            if(delay>0&&TrackingService.running&&Notifications.allowed(this)){main.postDelayed(()->{try{Notifications.preview(getApplicationContext());}catch(RuntimeException failure){message("后台测试未启动，请重新打开应用");}},Math.min(5,delay)*1000L);message("5 秒后开始闹钟测试，可先返回桌面");}
            else main.post(()->authorize("notificationTest"));return;
        }
        if(action.equals("stopAlarm")){AlarmSession.stop();return;}
        if(action.equals("previewTone")){String uri=input.optString("uri"),name=input.optString("name");main.post(()->tonePreview.start(uri,name));return;}
        if(action.equals("soundEnabled")||action.equals("vibrationEnabled")){
            String mode=AlarmSettings.mode(this);boolean sound=AlarmSettings.sound(mode),vibrate=AlarmSettings.vibrate(mode);
            if(action.equals("soundEnabled"))sound=input.optBoolean("enabled");else vibrate=input.optBoolean("enabled");
            AlarmSettings.mode(this,AlarmSettings.combine(sound,vibrate));AlarmSession.stop();main.post(tonePreview::stop);return;
        }
        if(action.equals("backgroundSettings")){
            main.post(()->new AlertDialog.Builder(this).setTitle("允许后台位置提醒").setMessage("为了在切换应用或锁屏后继续判断到达，请在系统权限中将位置设为“始终允许”，并开启精确位置。位置仅用于本机待办判断；暂停提醒后停止持续定位。")
                .setNegativeButton("稍后",null).setPositiveButton("去设置",(d,w)->{if(Build.VERSION.SDK_INT==29)requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},11);else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}).show());return;
        }
        if(action.equals("batterySettings")){
            main.post(()->new AlertDialog.Builder(this).setTitle("顺手的后台耗电设置").setMessage(BatterySettings.instructions())
                .setNegativeButton("稍后",null).setPositiveButton("去设置",(d,w)->BatterySettings.open(this)).show());return;
        }
        if(action.equals("alertMode")){
            AlarmSettings.mode(this,input.optString("mode"));
            AlarmSession.stop();
            main.post(tonePreview::stop);
            return;
        }
        if(action.equals("defaultTone")){main.post(tonePreview::stop);AlarmSession.stop();AlarmSettings.sound(this,null,"系统默认闹钟铃声");message("已恢复系统闹钟铃声");return;}
        if(action.equals("listTones")){js("window.receiveTones("+AlarmSettings.tones(this)+")");return;}
        if(action.equals("applyTone")){String name=input.optString("name").trim();if(name.isEmpty())throw new IllegalArgumentException("请选择铃声");main.post(tonePreview::stop);AlarmSession.stop();AlarmSettings.sound(this,Uri.parse(input.optString("uri")),name);message("已使用 "+name);return;}
        if(action.equals("pickMap")){
            if(s.hasAppMapKey()&&!s.consent&&input.optBoolean("consent")){
                s.consent=true;
                Store.save(this);
            }
            if(!MapGateway.ready(this))throw new IllegalArgumentException("请先配置高德 Android Key 并同意服务");
            Intent picker=new Intent(this,MapPickActivity.class);
            JSONObject place=input.optJSONObject("place");
            if(place!=null)picker.putExtra(MapPickActivity.INITIAL_PLACE,place.toString());
            main.post(()->startActivityForResult(picker,30));
            return;
        }
        if(action.equals("pickTone")||action.equals("pickAudio")){
            AlarmSession.stop();boolean file=action.equals("pickAudio");
            main.post(()->{try{
                Intent picker=file?new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION):new Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true).putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,AlarmSettings.uri(this));
                startActivityForResult(picker,file?21:20);
            }catch(ActivityNotFoundException unavailable){message("手机暂不支持该选择器，请使用另一种铃声来源");}});return;
        }
        if(action.equals("saveKey")){
            String key=input.optString("key").trim();if(!key.matches("[A-Za-z0-9]{20,80}")||!input.optBoolean("consent"))throw new IllegalArgumentException("填写 Android Key，并确认同意高德服务");
            s.key=key;s.consent=true;s.cache.invalidate();s.cache.blocked=false;s.cache.attemptedAt=0;s.cache.fetchedAt=0;s.cache.error="";s.cache.result="STALE";s.places.removeIf(p->p.category.equals("market"));s.gcjFix=Store.needsGcj(s)?Coordinates.convert(this,s.realFix):null;Store.save(this);message("高德 Key 已保存");return;
        }
        if(action.equals("clearKey")){
            s.key="";s.consent=false;s.gcjFix=null;s.cache.invalidate();s.cache.blocked=false;s.cache.fetchedAt=0;s.cache.result="NOT_CONFIGURED";s.cache.error="";s.places.removeIf(p->p.category.equals("market"));Store.save(this);message("高德服务已关闭");return;
        }
        if(action.equals("refreshNearby")){
            if(!MapGateway.ready(this)){message(NearbyPlaces.refresh(this,true));return;}
            if(s.cache.inFlight||nearbyLocating){message("正在刷新，请等待本次结果");return;}
            long wait=s.cache.retryAfter(System.currentTimeMillis(),true);
            if(wait>0){message("请在 "+((wait+999)/1000)+" 秒后重试");return;}
            main.post(()->authorize("nearby"));return;
        }
        if(action.equals("moreNearby")){message(NearbyPlaces.more(this));return;}
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==30){
            if(resultCode!=RESULT_OK||data==null)return;
            Place picked=new Place();
            picked.name=data.getStringExtra("name");picked.address=data.getStringExtra("address");
            picked.lat=data.getDoubleExtra("lat",Double.NaN);picked.lon=data.getDoubleExtra("lon",Double.NaN);
            picked.system=data.getStringExtra("system");picked.domain="real";
            js("window.receivePlace("+Store.placeJson(picked)+")");
            return;
        }
        if((requestCode!=20&&requestCode!=21)||resultCode!=RESULT_OK||data==null)return;
        Uri chosen=requestCode==21?data.getData():(Uri)data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if(chosen==null)return;
        if(requestCode==21){try{getContentResolver().takePersistableUriPermission(chosen,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException denied){message("无法保存此音频的访问权限，请换一个本地音频文件");return;}}
        AppJobs.run(()->{
            String name="自定义铃声";
            try{
                if(requestCode==21){try(android.database.Cursor cursor=getContentResolver().query(chosen,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}}
                else {android.media.Ringtone tone=RingtoneManager.getRingtone(this,chosen);if(tone!=null)name=tone.getTitle(this);}
            }catch(Exception ignored){}
            AlarmSettings.sound(this,chosen,name);message("铃声已保存，可点击测试提醒试听");push();
        });
    }
    String fingerprint(){
        try{
            PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
            byte[] cert=Build.VERSION.SDK_INT>=28?p.signingInfo.getApkContentsSigners()[0].toByteArray():p.signatures[0].toByteArray();
            StringBuilder text=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-1").digest(cert)){if(text.length()>0)text.append(':');text.append(String.format(Locale.US,"%02X",b));}return text.toString();
        }catch(Exception failure){return "请从实际 APK 获取";}
    }
}
