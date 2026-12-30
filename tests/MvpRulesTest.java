package cn.nearby.todo.demo;

import java.util.*;
import static cn.nearby.todo.demo.RuleEngine.*;

public final class MvpRulesTest {
    static int checks;static final long NOW=1800000000000L;
    static void check(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
    static Fix fix(double metres,long time){Fix f=new Fix();f.lat=metres/111195.0;f.lon=0;f.time=time;f.accuracy=10;f.domain="real";return f;}
    static Place place(String id,double metres,boolean category){Place p=new Place();p.id=id;p.name=id;p.lat=metres/111195.0;p.domain="real";p.category=category?"market":"";p.fetchedAt=category?NOW:0;return p;}
    static Task task(boolean category){Task t=new Task();t.id="task";t.domain="real";t.placeId="p";t.kind=category?"category":"fixed";return t;}
    static int step(Task t,double metres,long time,List<Place> places){return evaluate(t,places,fix(metres,time),time).size();}
    public static void main(String[] args) {
        List<Place> one=Arrays.asList(place("p",0,false));Task t=task(false);
        Task once=task(false);
        step(once,800,NOW,one);
        check(step(once,10,NOW+1,one)==1 && once.state.equals("active"),"hit only queues notification");
        int[] posts={0};
        check(!submitOnce(once,2,()->posts[0]++),"reject stale revision");
        try { submitOnce(once,1,()->{throw new IllegalStateException("blocked");}); }
        catch (IllegalStateException expected) { check(once.state.equals("active"),"retry failed notification"); }
        check(submitOnce(once,1,()->posts[0]++),"submit notification");
        check(once.state.equals("completed"),"automatic completion");
        check(!submitOnce(once,1,()->posts[0]++) && posts[0]==1,"one notification only");
        long later=NOW+COOLDOWN+100;
        step(once,800,later,one);step(once,800,later+1,one);
        check(step(once,10,later+2,one)==0,"no repeat after cooldown");
        beginSession(once);
        step(once,800,later+3,one);
        check(step(once,10,later+4,one)==0,"no repeat after restart");
        check(step(t,800,NOW,one)==0,"initial outside");
        check(step(t,100,NOW+1,one)==1,"arrival");
        check(step(t,100,NOW+2,one)==0,"same visit");
        check(step(t,400,NOW+3,one)==0,"buffer");
        step(t,500,NOW+4,one);step(t,500,NOW+4,one);
        check(t.visits.get("p").inside==1&&t.visits.get("p").outsideSamples==1,"duplicate sample is not two exits");
        step(t,100,NOW+5,one);check(t.visits.get("p").inside==1,"single drift does not rearm");
        step(t,500,NOW+6,one);step(t,500,NOW+7,one);check(t.visits.get("p").inside==0,"two outside samples rearm");
        check(step(t,100,NOW+8,one)==0,"cooldown suppressed arrival");
        check(step(t,100,NOW+COOLDOWN+9,one)==0,"cooldown never queues an arrival");
        step(t,500,NOW+COOLDOWN+10,one);step(t,500,NOW+COOLDOWN+11,one);
        check(step(t,100,NOW+COOLDOWN+12,one)==1,"new visit after cooldown");
        beginSession(t);check(step(t,100,NOW+COOLDOWN+13,one)==0,"session restart within place stays quiet");
        check(t.lastAuto==NOW+COOLDOWN+12,"restart preserves cooldown");
        t=task(false);check(step(t,0,NOW,one)==0,"creation inside waits");
        t=task(false);check(!validFix(null,NOW),"missing fix");
        Fix bad=fix(0,NOW+1);check(!validFix(bad,NOW),"future position rejected");
        bad=fix(0,NOW-MAX_FIX_AGE-1);check(!validFix(bad,NOW),"old position rejected");
        bad=fix(0,NOW);bad.accuracy=Double.NaN;check(!validFix(bad,NOW),"NaN precision rejected");
        bad=fix(0,NOW);bad.lat=Double.NaN;check(!validFix(bad,NOW),"NaN coordinate rejected");
        bad=fix(0,NOW);bad.accuracy=151;check(!validFix(bad,NOW),"poor precision rejected");
        bad=fix(0,NOW);bad.system="GCJ02";check(evaluate(t,one,bad,NOW).isEmpty(),"coordinate systems never mixed");
        t=task(false);step(t,800,NOW,one);t.state="completed";check(step(t,0,NOW+1,one)==0,"completed quiet");
        t=task(false);step(t,800,NOW,one);t.visits.clear();check(step(t,0,NOW+1,one)==0,"edited location rebaselines");
        List<Place> markets=Arrays.asList(place("a",0,true),place("b",40,true));t=task(true);
        step(t,800,NOW,markets);check(step(t,0,NOW+1,markets)==1,"multiple stores produce one hit");
        check(step(t,40,NOW+2,markets)==0,"other store shares task cooldown");
        t=task(true);step(t,800,NOW,markets);check(step(t,0,NOW+CANDIDATE_TTL,markets)==0,"expired candidates ignored");
        Place fixed=place("p",0,false);t=task(false);step(t,800,NOW,Arrays.asList(fixed));check(step(t,0,NOW+CANDIDATE_TTL,Arrays.asList(fixed))==1,"fixed places have no candidate TTL");
        CandidatePolicy c=new CandidatePolicy();
        check(c.due(NOW,0,0,false),"initial candidate query due");long token=c.begin(NOW);
        check(!c.due(NOW+600001,0,0,true),"one request in flight");
        check(c.accepts(token),"current callback accepted");c.finish(token,NOW,0,0,"OK","");
        check(c.fresh(NOW+1000),"fresh cache");
        check(!c.due(NOW+600001,0,0,false),"no polling without movement or expiry");
        check(!c.due(NOW+500000,.02,0,false),"movement still needs ten minutes");
        check(c.due(NOW+600000,.02,0,false),"movement and time gate");
        check(!c.due(NOW+29999,0,0,true),"manual refresh budget");
        check(c.due(NOW+30000,0,0,true),"manual refresh after 30 seconds");
        check(c.retryAfter(NOW+1000,true)==29000,"manual UI exposes remaining wait");
        check(c.retryAfter(NOW+30000,true)==0,"manual countdown reaches zero");
        check(c.retryAfter(NOW-1,true)==30000,"backwards clock cannot bypass refresh budget");
        check(c.due(NOW+CANDIDATE_TTL,0,0,false),"expired cache refreshes even stationary");
        token=c.begin(NOW+600000);c.invalidate();check(!c.accepts(token),"pause rejects late callback");
        token=c.begin(NOW+1200000);c.finish(token,NOW+1200000,0,0,"AUTH","bad signature");
        check(!c.due(NOW+2400000,.02,0,false),"auth blocks automatic calls");
        check(c.due(NOW+2400000,.02,0,true),"explicit user recovery permitted");
        token=c.begin(NOW+2400000);c.finish(token,NOW+2400000,.02,0,"EMPTY","");
        check(c.fresh(NOW+2400001)&&c.result.equals("EMPTY")&&!c.blocked,"empty is success, not a network failure");
        check(!c.fresh(NOW-1),"future cache not fresh");
        System.out.println("PASS: "+checks+" MVP rule/policy checks");
    }
}
