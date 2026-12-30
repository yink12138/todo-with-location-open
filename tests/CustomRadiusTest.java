package cn.nearby.todo.demo;

import java.util.*;
import static cn.nearby.todo.demo.RuleEngine.*;

public final class CustomRadiusTest {
    static int checks;
    static final long NOW=1800000000000L;
    static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    static Fix fix(double metres,long time,double accuracy){Fix f=new Fix();f.lat=Math.toDegrees(metres/6371000.0);f.time=time;f.accuracy=accuracy;return f;}
    static Task task(int radius){Task t=new Task();t.radius=radius;t.placeId="p";return t;}
    static int step(Task t,double metres,long time,double accuracy){Place p=new Place();p.id="p";return evaluate(t,Arrays.asList(p),fix(metres,time,accuracy),time).size();}
    public static void main(String[] args){
        for(int radius:new int[]{10,11,50,100,125,300,499,500}){
            check(validRadius(radius),"valid radius "+radius);
            Task t=task(radius);
            check(step(t,radius+1,NOW,5)==0,"start outside "+radius);
            check(step(t,radius+.001,NOW+1,5)==0,"outside threshold "+radius);
            check(step(t,radius-.001,NOW+2,5)==1,"inside threshold "+radius);
            check(step(t,0,NOW+3,5)==0,"deduplicate "+radius);
            step(t,radius+Math.max(10,radius/2)-.1,NOW+4,5);
            check(t.visits.get("p").inside==1,"buffer holds "+radius);
            double outside=radius+Math.max(10,radius/2)+1;
            step(t,outside,NOW+5,5);check(t.visits.get("p").inside==1,"one drift does not rearm "+radius);
            step(t,outside,NOW+6,5);check(t.visits.get("p").inside==0,"two outside samples rearm "+radius);
            check(step(t,0,NOW+COOLDOWN+7,5)==1,"next visit "+radius);
            t=task(radius);check(step(t,0,NOW,5)==0,"creation inside stays silent "+radius);
            t=task(radius);step(t,radius+1,NOW,5);
            check(step(t,0,NOW+1,Math.min(151,radius+1))==0,"poor accuracy stays silent "+radius);
        }
        for(double invalid:new double[]{0,9,501,1000,10.5,Double.NaN,Double.POSITIVE_INFINITY})check(!validRadius(invalid),"reject invalid radius "+invalid);
        check(new Task().radius==300,"legacy default stays 300");
        for(int radius:new int[]{10,125,500}){
            check(withinRadius(radius,radius),"inclusive radius "+radius);
            check(!withinRadius(radius+.001,radius),"outside boundary "+radius);
            Task boundary=task(radius);step(boundary,radius+1,NOW,5);check(step(boundary,radius,NOW+1,5)==1,"exact coordinate boundary triggers "+radius);
        }
        Task completed=task(100);step(completed,500,NOW,5);completed.state="completed";
        check(step(completed,100,NOW+1,5)==0,"completed task cannot trigger on arrival");
        check(locationInterval(10)==2000&&locationInterval(50)==2000,"small ranges request frequent samples");
        check(locationInterval(51)==5000&&locationInterval(150)==5000,"medium ranges keep five-second samples");
        check(locationInterval(151)==20000&&locationInterval(500)==20000,"large ranges retain original interval");
        Task bad=task(9);check(step(bad,30,NOW,5)==0&&step(bad,0,NOW+1,5)==0,"invalid persisted radius cannot trigger");
        Task small=task(10);step(small,25,NOW,5);check(step(small,0,NOW+1,11)==0,"10m waits for accurate fix");check(step(small,0,NOW+2,5)==1,"accurate fix can trigger after poor fix");
        System.out.println("PASS: "+checks+" custom radius checks");
    }
}
