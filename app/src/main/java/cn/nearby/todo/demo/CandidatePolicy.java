package cn.nearby.todo.demo;

/** Search budgeting is independent of Android and the map SDK. */
public final class CandidatePolicy {
    public static final long AUTO_INTERVAL=600000L, MANUAL_INTERVAL=30000L, TIMEOUT=15000L;
    public long attemptedAt, fetchedAt, generation;
    public double centerLat, centerLon;
    public boolean inFlight, blocked;
    public String result="NOT_CONFIGURED", error="";
    public boolean fresh(long now){return fetchedAt>0&&fetchedAt<=now&&now-fetchedAt<RuleEngine.CANDIDATE_TTL;}
    public long retryAfter(long now,boolean manual){
        if(attemptedAt<=0)return 0;
        long interval=manual?MANUAL_INTERVAL:AUTO_INTERVAL;
        return now<attemptedAt?interval:Math.max(0,interval-(now-attemptedAt));
    }
    public boolean due(long now,double lat,double lon,boolean manual){
        if(inFlight||(!manual&&blocked))return false;
        if(retryAfter(now,manual)>0)return false;
        return manual||!fresh(now)||RuleEngine.distance(centerLat,centerLon,lat,lon)>1000;
    }
    public long begin(long now){attemptedAt=now;inFlight=true;return ++generation;}
    public boolean accepts(long token){return inFlight&&generation==token;}
    public void invalidate(){generation++;inFlight=false;}
    public void finish(long token,long now,double lat,double lon,String outcome,String detail){
        if(!accepts(token))return;
        inFlight=false;result=outcome;error=detail;blocked=outcome.equals("AUTH")||outcome.equals("QUOTA");
        if(outcome.equals("OK")||outcome.equals("EMPTY")){fetchedAt=now;centerLat=lat;centerLon=lon;}
    }
}
