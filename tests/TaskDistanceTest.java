package cn.nearby.todo.demo;

import static cn.nearby.todo.demo.RuleEngine.*;

public final class TaskDistanceTest {
    static int checks;
    static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    static Fix fix(double lat,double lon,String system,long now){Fix f=new Fix();f.lat=lat;f.lon=lon;f.system=system;f.domain="real";f.time=now;f.accuracy=20;return f;}
    public static void main(String[] args){
        long now=1000000;Place p=new Place();p.lat=31;p.lon=121;p.domain="real";
        Fix raw=fix(31+900/111195.0,121,"WGS84",now);
        Fix gcj=fix(31+100/111195.0,121,"GCJ02",now);
        check(Math.abs(TaskDistance.metres(p,raw,gcj,now)-900)<1,"WGS84 target uses raw location");
        p.system="GCJ02";
        check(Math.abs(TaskDistance.metres(p,raw,gcj,now)-100)<1,"GCJ02 target uses converted location, not raw");
        check(TaskDistance.metres(p,raw,null,now)==null,"missing conversion cannot fall back to WGS84");
        gcj.time=now-MAX_FIX_AGE-1;check(TaskDistance.metres(p,raw,gcj,now)==null,"stale converted position hides distance");
        gcj.time=now;gcj.accuracy=151;check(TaskDistance.metres(p,raw,gcj,now)==null,"inaccurate position hides distance");
        gcj.accuracy=20;gcj.system="WGS84";check(TaskDistance.metres(p,raw,gcj,now)==null,"mislabeled source rejected");
        gcj.system="GCJ02";gcj.domain="demo";check(TaskDistance.metres(p,raw,gcj,now)==null,"demo and real coordinates cannot mix");
        gcj.domain="real";p.lat=Double.NaN;check(TaskDistance.metres(p,raw,gcj,now)==null,"invalid target rejected");
        check(TaskDistance.metres(null,raw,gcj,now)==null,"missing target has no distance");
        p.lat=31;p.system="unknown";check(TaskDistance.metres(p,raw,gcj,now)==null,"unknown coordinate system rejected");
        check(TaskDistance.kilometres(null).isEmpty(),"no fix");
        check(TaskDistance.kilometres(Double.NaN).isEmpty(),"invalid number");
        check(TaskDistance.kilometres(-1d).isEmpty(),"negative distance");
        check(TaskDistance.kilometres(0d).equals("0 千米"),"same point");
        check(TaskDistance.kilometres(0.4).equals("不足 0.001 千米"),"sub-metre");
        check(TaskDistance.kilometres(1d).equals("0.001 千米"),"one metre");
        check(TaskDistance.kilometres(125d).equals("0.125 千米"),"short distance");
        check(TaskDistance.kilometres(300d).equals("0.3 千米"),"no trailing zero");
        check(TaskDistance.kilometres(1000d).equals("1 千米"),"kilometre boundary");
        check(TaskDistance.kilometres(1059069d).equals("1059.07 千米"),"long distance");
        System.out.println("PASS: "+checks+" task distance checks");
    }
}
