package cn.nearby.todo.demo;

import java.util.*;
import cn.nearby.todo.demo.RuleEngine.Fix;
import cn.nearby.todo.demo.RuleEngine.Place;

/** Offline regressions. Distances are synthetic kilometres, names include observed AMap results. */
public class SearchCases {
    static final Fix pin = new Fix();
    static int checks;
    static List<String> failures = new ArrayList<>();
    static Place at(String name, double km) {
        Place p = new Place();
        p.name = name;
        p.lat = km / 111.195;
        return p;
    }
    static void verify(String label, boolean ok) {
        checks++;
        if (!ok) failures.add(label);
    }
    static void first(String query, Place expected, Place... others) {
        List<Place> rows = new ArrayList<>(Arrays.asList(others));
        rows.add(expected);
        PlaceRanking.rank(rows, query, pin);
        verify(query + " -> " + rows.get(0).name, rows.get(0) == expected);
    }
    public static void main(String[] args) {
        for (double km : new double[]{9.99,10.01,10.51}) {
            first("奉节站",at("奉节站",km),at("冻品汇奉节站",3.46),at("菜鸟速递奉节站",7.99));
        }
        first("北京南站",at("北京南站",1163),at("北京南站(地铁站)",1162),at("北京南站(北进站口)",1161));
        first("北京南站地铁站",at("北京南站(地铁站)",1163),at("北京南站",1162));
        first("奉节县人民医院停车场",at("奉节县人民医院停车场",0.5),at("奉节县人民医院",0.4));
        first("蜜雪冰城",at("蜜雪冰城(永安中学店)",1.23),at("蜜雪冰城",38.26),at("蜜雪冰城（海城金街店）",2.2));
        first("瑞幸咖啡",at("luckin coffee 瑞幸咖啡(奉节饭店临街店)",1.93),at("瑞幸咖啡",106.43));
        first("星巴克",at("星巴克(万达店)",1),at("星巴克",11),at("星巴克停车场",0.1));
        first("KFC",at("肯德基(奉节店)",2.14),at("肯德基(奉节万达店)",7.54));
        first("中国银行",at("中国银行(奉节支行)",1.9),at("中国银行",246.57),at("中国银行ATM",0.1));
        first("工商银行",at("中国工商银行(夔州支行)",2),at("中国工商银行24小时自助银行(重庆彩云湖支行)",0.5));
        first("农业银行",at("中国农业银行奉节县支行",2),at("中国农业银行",8.89));
        first("中医院",at("奉节县中医院新院区",2),at("中医院停车场",0.1));
        first("奉节县中医院",at("奉节县中医院三台院区",1.9),at("奉节华西医院-李美南中医诊所",1.4));
        first("一 门 诊",at("奉节县中医院一门诊部",1.61),at("一门诊",300),at("一门诊停车场",0.4));
        first("便利店",at("好邻居便利店(一店)",0.2),at("口口村便利店",1));
        first("超市",at("民心超市",1),at("机电超市",2));
        first("药店",at("麦克药房(夔州路店)",0.72),at("寿源福药房",0.9));
        first("加油站",at("中国石油加油站",0.5),at("中国石化加油站",2));
        first("停车场",at("医院停车场",0.5),at("学校停车场",1));
        Place palace = at("故宫博物院",1100);
        List<Place> ambiguous = Arrays.asList(palace,at("北京故宫文具店",1300));
        PlaceRanking.rank(ambiguous,"北京故宫",pin);
        verify("provider order",ambiguous.get(0)==palace);
        Place rail=at("奉节站",8), pharmacy=at("大参林(永安路店)",0.4);
        rail.poiType="150200";
        pharmacy.poiType="090601";
        first("高铁站",rail,at("菜鸟速递奉节站",0.1));
        first("药店",pharmacy,at("大药房",1.1));
        Place atm=at("中国银行(分行)",0.1);
        atm.poiType="160300";
        first("中国银行",at("中国银行（奉节支行）",1.9),atm);
        Place branch=at("中国银行(奉节支行)",1.9);
        verify("include nearby",PlaceRanking.localMatch(branch,"中国银行",pin));
        verify("no duplicate query",!PlaceRanking.needsLocalSearch(Arrays.asList(branch),"中国银行",pin));
        verify("missing branch",PlaceRanking.needsLocalSearch(Arrays.asList(atm),"中国银行",pin));
        verify("station beyond 10km",!PlaceRanking.needsLocalSearch(Arrays.asList(at("奉节站",10.51)),"奉节站",pin));
        verify("no pin",!PlaceRanking.needsLocalSearch(Collections.emptyList(),"超市",null));
        verify("short query",!PlaceRanking.needsLocalSearch(Collections.emptyList(),"站",pin));
        verify("invalid code",!PlaceRanking.matchesIdentifier(at("不存在工作室",100),"不存在的地点ZXQ989211"));
        Place address=at("仓库",1);
        address.address="A区 ZXQ989211";
        verify("address code",PlaceRanking.matchesIdentifier(address,"仓库zxq989211"));
        verify("alias",PlaceRanking.matchesIdentifier(at("肯德基",1),"KFC"));
        verify("brand within landmark",!PlaceRanking.localMatch(at("瑞幸咖啡(北京南站店)",1),"北京南站",pin));
        Place a=at("蜜雪冰城(广场店)",1), b=at("蜜雪冰城(商场店)",2);
        first("蜜雪冰城",a,b);
        pin.lat=b.lat;
        first("蜜雪冰城",b,a);
        pin.lat=0;
        first("蜜雪冰城",a,b);
        if (!failures.isEmpty()) throw new AssertionError(failures.size()+"/"+checks+" failed: "+failures);
        System.out.println("Search cases: "+checks+" passed");
    }
}
