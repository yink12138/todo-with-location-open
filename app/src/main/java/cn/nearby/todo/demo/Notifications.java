package cn.nearby.todo.demo;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.provider.Settings;
import android.widget.RemoteViews;
import org.json.JSONObject;
import static cn.nearby.todo.demo.RuleEngine.*;

final class Notifications {
    static final String TASKS="nearby-task-alarms", SERVICE="nearby-service";
    static void channels(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        NotificationChannel tasks=new NotificationChannel(TASKS,"待办闹钟提醒",NotificationManager.IMPORTANCE_HIGH);
        tasks.setDescription("闹钟式持续提醒的通知与停止按钮；铃声和震动在应用内设置");
        tasks.enableVibration(false);tasks.setSound(null,null);
        n.createNotificationChannel(tasks);
        n.createNotificationChannel(new NotificationChannel(SERVICE,"位置提醒运行状态",NotificationManager.IMPORTANCE_LOW));
    }
    static Intent settings(Context c){return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,TASKS);}
    static JSONObject preferences(Context c){
        channels(c);NotificationManager manager=c.getSystemService(NotificationManager.class);NotificationChannel channel=manager.getNotificationChannel(TASKS);
        JSONObject result=Store.object();Store.put(result,"enabled",allowed(c));Store.put(result,"soundEnabled",AlarmSettings.sound(c));Store.put(result,"vibrationEnabled",AlarmSettings.vibrate(c));Store.put(result,"mode",AlarmSettings.mode(c));Store.put(result,"ringtoneName",AlarmSettings.name(c));Store.put(result,"durationSeconds",AlarmSettings.DURATION/1000);
        Store.put(result,"fullScreenAllowed",Build.VERSION.SDK_INT<34||manager.canUseFullScreenIntent());
        Store.put(result,"highPriority",channel.getImportance()>=NotificationManager.IMPORTANCE_HIGH);
        Store.put(result,"alarmVolume",c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM));Store.put(result,"interruptionFilter",manager.getCurrentInterruptionFilter());return result;
    }
    static void preview(Context c){
        if(!allowed(c))throw new IllegalStateException("请先开启待办通知权限");
        if(!TrackingService.preview())c.startForegroundService(new Intent(c,PreviewAlarmService.class));
    }
    static Notification previewNotification(Context c){return ringing(c,null);}
    static Notification ringing(Context c,Task task){
        boolean test=task==null;String id=test?"":task.id;long revision=test?0:task.revision;
        RemoteViews compact=new RemoteViews(c.getPackageName(),R.layout.notification_alarm);
        compact.setTextViewText(R.id.alarm_title,test?"顺手 · 提醒测试":task.title);
        compact.setOnClickPendingIntent(R.id.alarm_stop,action(c,"stopAlarm",id,revision));
        Notification.Builder builder=new Notification.Builder(c,TASKS).setSmallIcon(R.drawable.ic_pin).setContentTitle(test?"顺手 · 闹钟提醒测试":task.title).setContentText("持续提醒中，点“关闭提醒”停止本次铃声与震动").setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setCustomContentView(compact).setStyle(new Notification.DecoratedCustomViewStyle()).setContentIntent(test?open(c,id,revision):AlarmActivity.pending(c,task)).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"关闭提醒",action(c,"stopAlarm",id,revision)).build());
        return builder.build();
    }
    static boolean allowed(Context c){
        channels(c);
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager n=c.getSystemService(NotificationManager.class);
        return n.areNotificationsEnabled()&&n.getNotificationChannel(TASKS).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static PendingIntent open(Context c,String task,long revision){
        Intent i=new Intent(c,MainActivity.class).setData(Uri.parse("nearbytodo://open/"+Uri.encode(task)+"/"+revision)).putExtra("taskId",task).putExtra("revision",revision).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static PendingIntent action(Context c,String operation,String task,long revision){
        Intent i=new Intent(c,ReminderReceiver.class).setAction(operation).setData(Uri.parse("nearbytodo://"+operation+"/"+Uri.encode(task)+"/"+revision)).putExtra("taskId",task).putExtra("revision",revision);
        return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static Notification service(Context c,String text){
        channels(c);
        return new Notification.Builder(c,SERVICE).setSmallIcon(R.drawable.ic_pin).setContentTitle("顺手 · 正在监测未完成的待办").setContentText(text).setContentIntent(open(c,"",0)).setOngoing(true).setOnlyAlertOnce(true).build();
    }
    static void post(Context c,Task t,Place p,double distance){
        if(!allowed(c))throw new IllegalStateException("任务通知不可用");
        String label=TaskDistance.kilometres(distance);
        String text="已自动完成 · "+(label.isEmpty()?p.name:p.name+" · 直线距离 "+label);
        Notification.Builder arrival=new Notification.Builder(c,TASKS).setSmallIcon(R.drawable.ic_pin).setContentTitle(t.title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setCategory(Notification.CATEGORY_ALARM).setContentIntent(open(c,t.id,t.revision)).setAutoCancel(true).setOnlyAlertOnce(true);
        if(!"notification".equals(AlarmSettings.mode(c))){
            arrival.addAction(new Notification.Action.Builder(null,"关闭提醒",action(c,"stopAlarm",t.id,t.revision)).build());
            arrival.setFullScreenIntent(AlarmActivity.pending(c,t),true);
        }
        c.getSystemService(NotificationManager.class).notify(t.id,100,arrival.build());
    }
    static void cancel(Context c,String task){
        AlarmSession.stopTask(task,-1);
        NotificationManager n=c.getSystemService(NotificationManager.class);n.cancel(task,100);n.cancel(100+(task.hashCode()&0x3fffffff));
        // Cancel alarms made by the older demo, without scheduling new ones.
        Intent i=new Intent(c,ReminderReceiver.class).setAction("alarm").putExtra("taskId",task);
        PendingIntent old=PendingIntent.getBroadcast(c,("alarm"+task).hashCode(),i,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(old!=null){c.getSystemService(AlarmManager.class).cancel(old);old.cancel();}
    }
    static void cancelTasks(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        for(android.service.notification.StatusBarNotification notification:n.getActiveNotifications())if(!notification.isOngoing())n.cancel(notification.getTag(),notification.getId());
    }
}
