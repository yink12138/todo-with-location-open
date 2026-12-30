package cn.nearby.todo.demo;
import java.time.*;
import java.util.*;
public class RuleEngineTest {
    static int checks=0; static long now=1800000000000L;
    static RuleEngine.Place place(String id,double lat){RuleEngine.Place p=new RuleEngine.Place();p.id=id;p.name=id;p.lat=lat;p.lon=0;p.category="market";return p;}
    static RuleEngine.Task task(){RuleEngine.Task t=new RuleEngine.Task();t.id="t";t.title="test";t.placeId="p";return t;}
    static RuleEngine.Fix fix(double lat,long time){RuleEngine.Fix f=new RuleEngine.Fix();f.lat=lat;f.lon=0;f.time=time;f.accuracy=10;return f;}
    static int step(RuleEngine.Task t,double lat,long tm){return RuleEngine.evaluate(t,Arrays.asList(place("p",0)),fix(lat,tm),tm).size();}
    static void ok(boolean x,String msg){checks++;if(!x)throw new AssertionError(msg);}
    public static void main(String[]args){
        RuleEngine.Task t=task();ok(step(t,.02,now)==0,"outside initial");ok(step(t,.001,now+1)==1,"arrival");ok(step(t,.001,now+2)==0,"no same-visit repeat");
        ok(step(t,.0035,now+3)==0,"hysteresis band");step(t,.02,now+4);step(t,.02,now+5);ok(step(t,.001,now+6)==0,"cooldown");
        step(t,.02,now+RuleEngine.COOLDOWN+10);step(t,.02,now+RuleEngine.COOLDOWN+11);ok(step(t,.001,now+RuleEngine.COOLDOWN+12)==1,"new visit after cooldown");
        t=task();ok(step(t,0,now)==0,"initial inside waits");ok(step(t,0,now+1)==0,"initial inside remains quiet");
        t=task();t.trigger="leave";ok(step(t,.02,now)==0,"first outside not exit");step(t,0,now+1);ok(step(t,.02,now+2)==0,"exit needs confirmation");ok(step(t,.02,now+3)==1,"confirmed exit");ok(step(t,.02,now+4)==0,"exit once");
        t=task();t.state="paused";ok(step(t,0,now)==0,"paused");t.state="completed";ok(step(t,0,now)==0,"completed");
        t=task();RuleEngine.Fix f=fix(0,now-180000);ok(RuleEngine.evaluate(t,Arrays.asList(place("p",0)),f,now).isEmpty(),"stale ignored");
        f=fix(0,now);f.accuracy=200;ok(RuleEngine.evaluate(t,Arrays.asList(place("p",0)),f,now).isEmpty(),"poor accuracy ignored");
        f=fix(0,now);f.domain="real";ok(RuleEngine.evaluate(t,Arrays.asList(place("p",0)),f,now).isEmpty(),"demo isolated");
        f=fix(0,now);f.system="GCJ02";ok(RuleEngine.evaluate(t,Arrays.asList(place("p",0)),f,now).isEmpty(),"coordinate systems isolated");
        t=task();t.expires=now;ok(step(t,0,now)==0&&t.state.equals("expired"),"expiry");
        long late=LocalDate.now().atTime(23,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long early=LocalDate.now().atTime(1,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long noon=LocalDate.now().atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        ok(RuleEngine.inWindow("22:00","02:00",late),"overnight late");ok(RuleEngine.inWindow("22:00","02:00",early),"overnight early");ok(!RuleEngine.inWindow("22:00","02:00",noon),"overnight excludes noon");
        t=task();t.kind="category";List<RuleEngine.Place> ps=Arrays.asList(place("a",0),place("b",.0005));
        RuleEngine.evaluate(t,ps,fix(.02,now),now);ok(RuleEngine.evaluate(t,ps,fix(0,now+1),now+1).size()==1,"category dedupe");
        t=task();t.snoozeUntil=now+10;ok(!RuleEngine.takeDueSnooze(t,now),"snooze waits");ok(RuleEngine.takeDueSnooze(t,now+10),"snooze due");ok(!RuleEngine.takeDueSnooze(t,now+11),"snooze once");
        t.snoozeUntil=now+10;t.state="completed";ok(!RuleEngine.takeDueSnooze(t,now+20),"completion cancels snooze");
        ok(Math.abs(RuleEngine.distance(0,0,0,1)-111195)<10,"distance sanity");
        System.out.println("PASS: "+checks+" rule checks");
    }
}
