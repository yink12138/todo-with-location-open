package cn.nearby.todo.demo;

import android.content.*;

public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        if("stopAlarm".equals(intent.getAction())){AlarmSession.stopTask(intent.getStringExtra("taskId"),intent.getLongExtra("revision",-1));return;}
        PendingResult result=goAsync();Context app=c.getApplicationContext();
        AppJobs.run(()->{
            try{
                if("stop".equals(intent.getAction()))Store.stop(app,"位置提醒已暂停");
                else if("complete".equals(intent.getAction())){
                    String id=intent.getStringExtra("taskId");
                    if(id!=null)Store.complete(app,id,intent.getLongExtra("revision",-1));
                }
                // Older snooze/alarm/next intents have no effect in the MVP.
            }finally{result.finish();}
        });
    }
}
