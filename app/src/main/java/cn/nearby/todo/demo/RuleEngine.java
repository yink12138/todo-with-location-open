package cn.nearby.todo.demo;

import java.time.*;
import java.util.*;

/** Pure, deterministic rules. Coordinates from different systems never mix. */
public final class RuleEngine {
    public static final long COOLDOWN = 2 * 60 * 60 * 1000L;
    public static final long MAX_FIX_AGE = 120000L, CANDIDATE_TTL = 6 * 60 * 60 * 1000L;
    public static final int MIN_RADIUS=10, MAX_RADIUS=500, DEFAULT_RADIUS=300;
    public static boolean validRadius(double radius){return Double.isFinite(radius)&&radius>=MIN_RADIUS&&radius<=MAX_RADIUS&&radius==Math.rint(radius);}
    public static long locationInterval(int radius){return validRadius(radius)&&radius<=50?2000L:validRadius(radius)&&radius<=150?5000L:20000L;}
    /** Inclusive boundary; tolerance only compensates floating-point coordinate math. */
    public static boolean withinRadius(double metres,int radius){return Double.isFinite(metres)&&metres>=0&&metres<=radius+1e-7;}
    public static class Place {
        public transient String poiType = ""; // AMap search metadata, independent of reminder category.
        public String id="", name="", address="", category="", system="WGS84", domain="demo";
        public double lat, lon;
        public long fetchedAt;
    }
    public static class Visit {
        public int inside = -1, outsideSamples = 0, number = 0;
        public boolean notified = false;
        public long lastSampleTime;
    }
    public static class Task {
        public String id="", title="", kind="fixed", placeId="", category="market", trigger="arrive", state="active", domain="demo", start="", end="";
        public int radius=DEFAULT_RADIUS;
        public long expires=0, lastAuto=0, snoozeUntil=0;
        public long revision=1;
        public Map<String,Visit> visits = new HashMap<>();
        public Set<String> excluded = new HashSet<>();
    }
    public static class Fix {
        public double lat, lon, accuracy;
        public String system="WGS84", domain="demo";
        public long time;
    }
    public static class Hit {
        public Task task; public Place place; public double distance; public boolean snoozed;
        Hit(Task t,Place p,double d,boolean s){task=t;place=p;distance=d;snoozed=s;}
    }
    public static double distance(double a,double b,double c,double d) {
        double p=Math.toRadians(c-a), q=Math.toRadians(d-b);
        double s=Math.sin(p/2)*Math.sin(p/2)+Math.cos(Math.toRadians(a))*Math.cos(Math.toRadians(c))*Math.sin(q/2)*Math.sin(q/2);
        return 6371000*2*Math.atan2(Math.sqrt(s),Math.sqrt(Math.max(0,1-s)));
    }
    public static boolean inWindow(String start,String end,long now) {
        if(start.isEmpty()||end.isEmpty()||start.equals(end)) return true;
        try {
            LocalTime t=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime();
            LocalTime a=LocalTime.parse(start), b=LocalTime.parse(end);
            return a.isBefore(b) ? !t.isBefore(a)&&t.isBefore(b) : !t.isBefore(a)||t.isBefore(b);
        } catch(Exception e){ return false; }
    }
    public static boolean validFix(Fix f,long now) {
        return f!=null && Double.isFinite(f.lat)&&Double.isFinite(f.lon)&&Double.isFinite(f.accuracy)
            && Math.abs(f.lat)<=90&&Math.abs(f.lon)<=180&&f.accuracy>=0&&f.accuracy<=150
            && f.time>0&&f.time<=now&&now-f.time<=MAX_FIX_AGE;
    }
    // Crossing the boundary alone does not complete the task. A failed post can retry.
    static boolean submitOnce(Task task, long revision, Runnable post) {
        if (!"active".equals(task.state) || task.revision != revision) return false;
        post.run();
        task.state = "completed";
        task.snoozeUntil = 0;
        return true;
    }
    public static void beginSession(Task t) {
        for(Visit v:t.visits.values()){v.inside=-1;v.outsideSamples=0;v.lastSampleTime=0;}
    }
    public static List<Hit> evaluate(Task t,List<Place> all,Fix f,long now) {
        List<Hit> hits=new ArrayList<>();
        if(f==null||!t.domain.equals(f.domain)||!"active".equals(t.state)) return hits;
        if(t.expires>0&&now>=t.expires){t.state="expired";t.snoozeUntil=0;return hits;}
        if(!validRadius(t.radius)||!validFix(f,now)||f.accuracy>t.radius) return hits;
        List<Place> places=new ArrayList<>();
        for(Place p:all) if(p.domain.equals(t.domain)&&p.system.equals(f.system)&&!t.excluded.contains(p.id)&&
            (t.kind.equals("fixed")?p.id.equals(t.placeId):p.category.equals(t.category)&&(!t.domain.equals("real")||(p.fetchedAt>0&&p.fetchedAt<=now&&now-p.fetchedAt<CANDIDATE_TTL)))) places.add(p);
        places.sort((a,b)->{int order=Double.compare(distance(f.lat,f.lon,a.lat,a.lon),distance(f.lat,f.lon,b.lat,b.lon));return order==0?a.id.compareTo(b.id):order;});
        for(Place p:places){
            double d=distance(f.lat,f.lon,p.lat,p.lon);
            Visit v=t.visits.get(p.id);
            if(v==null){v=new Visit();t.visits.put(p.id,v);}
            if(f.time<=v.lastSampleTime)continue;
            v.lastSampleTime=f.time;
            boolean arrived=false, left=false;
            if(v.inside==-1){
                v.inside=withinRadius(d,t.radius)?1:0;if(v.inside==1)v.number=Math.max(1,v.number);
                // Creation/restoration within a place waits for the next visit.
                v.notified=v.inside==1&&t.trigger.equals("arrive");
            }else if(v.inside==0&&withinRadius(d,t.radius)){v.inside=1;v.number++;v.notified=false;arrived=true;}
            else if(v.inside==1){
                if(d>t.radius+Math.max(10,t.radius/2)){
                    if(++v.outsideSamples>=2){v.inside=0;v.outsideSamples=0;left=true;}
                }else v.outsideSamples=0;
            }
            boolean candidate=t.trigger.equals("arrive") ? v.inside==1&&!v.notified : left&&!v.notified;
            if(candidate&&inWindow(t.start,t.end,now)) {
                if(t.snoozeUntil>0 || (t.lastAuto>0&&now-t.lastAuto<COOLDOWN)) {v.notified=true;continue;}
                v.notified=true;t.lastAuto=now;hits.add(new Hit(t,p,d,false));
                for(Visit other:t.visits.values()) if(other.inside==1) other.notified=true;
            }
        }
        return hits;
    }
    public static boolean takeDueSnooze(Task t,long now){
        if(!t.state.equals("active")||(t.expires>0&&now>=t.expires)){t.snoozeUntil=0;return false;}
        if(t.snoozeUntil>0&&now>=t.snoozeUntil){t.snoozeUntil=0;return true;}return false;
    }
}
