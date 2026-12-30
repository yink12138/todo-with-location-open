package cn.nearby.todo.demo;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Read-only lock screen. The service owns playback, completion and the deadline. */
public final class AlarmActivity extends Activity {
    private static WeakReference<Activity> foreground = new WeakReference<>(null);
    private static WeakReference<AlarmActivity> screen = new WeakReference<>(null);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long generation = -1, waitUntil;
    private TextView title, place, remaining;
    private ScrollView content;

    private static Intent intent(Context c, String id, long revision) {
        return new Intent(c, AlarmActivity.class)
                .setData(Uri.parse("nearbytodo://alarm/"+Uri.encode(id)+"/"+revision))
                .putExtra("id",id).putExtra("revision",revision)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    static PendingIntent pending(Context c, Task task) {
        return PendingIntent.getActivity(c,0,intent(c,task.id,task.revision),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void resumed(Activity activity) {
        foreground = new WeakReference<>(activity);
        showActive();
    }

    static void paused(Activity activity) {
        if (foreground.get() == activity) foreground.clear();
    }

    static void showActive() {
        if (!AlarmSession.active || AlarmSession.preview) return;
        AlarmActivity current = screen.get();
        if (current != null && !current.isFinishing()) {
            current.refresh();
            return;
        }
        Activity owner = foreground.get();
        if (owner != null && !owner.isFinishing() && !owner.isDestroyed()) {
            owner.startActivity(intent(owner, AlarmSession.taskId, AlarmSession.revision));
        }
    }

    private int dp(int v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private void label(TextView view, int size, int color, boolean bold) {
        view.setGravity(Gravity.CENTER);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);
        view.setTextColor(color);
        if(bold)view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setIncludeFontPadding(false);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(0xff0a132b);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::dismiss);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff173768,0xff10264e,0xff0a132b}));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int top=insets.getSystemWindowInsetTop(), bottom=insets.getSystemWindowInsetBottom();
            v.setPadding(dp(26)+insets.getSystemWindowInsetLeft(),dp(18)+top,
                    dp(26)+insets.getSystemWindowInsetRight(),dp(24)+bottom);
            return insets;
        });
        boolean compact = getResources().getConfiguration().screenHeightDp < 500;
        TextView brand = new TextView(this);
        label(brand,15,0xffb8d9ff,true);
        brand.setText("顺手  ·  到达提醒");
        root.addView(brand,new LinearLayout.LayoutParams(-1,-2));

        content = new ScrollView(this);
        content.setFillViewport(true);
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER);
        details.setPadding(0,dp(10),0,dp(10));
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm a");
        label(clock,compact?26:54,Color.WHITE,false);
        clock.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        details.addView(clock);
        if (!compact) {
            ImageView pin = new ImageView(this);
            pin.setImageResource(R.drawable.ic_pin);
            pin.setColorFilter(0xff9acfff);
            pin.setPadding(dp(18),dp(18),dp(18),dp(18));
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(0x222b90ff);
            circle.setStroke(dp(1),0x5566baff);
            pin.setBackground(circle);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(74),dp(74));
            size.setMargins(0,dp(32),0,dp(24));
            details.addView(pin,size);
        }
        title = new TextView(this);
        label(title,compact?24:34,Color.WHITE,true);
        title.setLineSpacing(dp(3),1);
        details.addView(title,new LinearLayout.LayoutParams(-1,-2));
        place = new TextView(this);
        label(place,18,0xffc2ddff,false);
        place.setPadding(0,dp(14),0,0);
        details.addView(place,new LinearLayout.LayoutParams(-1,-2));
        content.addView(details,new ScrollView.LayoutParams(-1,-2));
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));

        remaining = new TextView(this);
        label(remaining,14,0xffaac1e2,false);
        remaining.setPadding(0,dp(8),0,dp(16));
        root.addView(remaining);
        Button stop = new Button(this);
        stop.setText("关闭提醒");
        label(stop,20,0xff10264e,true);
        stop.setMinHeight(dp(64));
        stop.setPadding(dp(16),dp(12),dp(16),dp(12));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xffaaddff);
        pill.setCornerRadius(dp(48));
        stop.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x40000000),pill,null));
        stop.setOnClickListener(v->dismiss());
        root.addView(stop,new LinearLayout.LayoutParams(dp(280),-2));
        setContentView(root);
        screen = new WeakReference<>(this);
        // The system may launch the notification before the service starts playback.
        waitUntil=SystemClock.elapsedRealtime()+2000;
        refresh();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        refresh();
    }
    private void refresh() {
        handler.removeCallbacksAndMessages(null);
        if(isFinishing()||isDestroyed())return;
        long now=SystemClock.elapsedRealtime();
        if(!AlarmSession.active || AlarmSession.preview || AlarmSession.endsAt<=now){
            if(generation<0 && now<waitUntil)handler.postDelayed(this::refresh,80);
            else finishAndRemoveTask();
            return;
        }
        if(generation!=AlarmSession.generation){
            generation=AlarmSession.generation;
            String destination="";
            synchronized(Store.class){
                Store.State s=Store.get(this);
                Task t=Store.find(s,AlarmSession.taskId);
                Place p=t==null?null:Store.findPlace(s,t.placeId);
                if(p!=null) destination=p.name;
            }
            title.setText(AlarmSession.title);
            place.setText(destination);
            place.setVisibility(destination.isEmpty()?View.GONE:View.VISIBLE);
            content.scrollTo(0,0);
        }
        long left=AlarmSession.endsAt-now;
        remaining.setText((left+999)/1000+" 秒后自动关闭");
        handler.postDelayed(this::refresh,Math.min(left,250));
    }

    private void dismiss(){
        if(generation==AlarmSession.generation && !AlarmSession.preview)AlarmSession.stop();
        finishAndRemoveTask();
    }
    @Override public void onBackPressed(){dismiss();}
    @Override protected void onDestroy(){
        handler.removeCallbacksAndMessages(null);
        if(screen.get()==this)screen.clear();
        super.onDestroy();
    }
}
