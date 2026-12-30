package cn.nearby.todo.demo;

import java.util.*;
import cn.nearby.todo.demo.RuleEngine.Place;

public class PlaceRankingTest {
    private static Place place(String name) {
        Place p = new Place();
        p.name = name;
        return p;
    }

    private static void check(String query, List<Place> results, Place... expected) {
        PlaceRanking.rank(results, query, null);
        if (!results.equals(Arrays.asList(expected))) throw new AssertionError(query);
    }

    public static void main(String[] args) {
        Place station = place("北京南站"), exit = place("北京南站-北出站口");
        Place bus = place("大北窑南(公交站)"), store = place("便利店(北京南站店)");
        bus.address = "北京南站方向";
        check("北京南站", Arrays.asList(exit, bus, station, store), station, exit, bus, store);
        check(" 北京 南站 ", Arrays.asList(exit, station), station, exit);
        Place same = place("北京南站");
        check("北京南站", Arrays.asList(exit, station, store, same), station, same, exit, store);
        Place palace = place("故宫博物院"), shop = place("北京故宫文具店");
        check("北京故宫", Arrays.asList(palace, shop), palace, shop);
        Place cafe = place("Ｃａｆｅ"), branch = place("Cafe(广场店)");
        check("cafe", Arrays.asList(branch, cafe), cafe, branch);
        check("", Arrays.asList(exit, station), exit, station);
        RuleEngine.Fix center = new RuleEngine.Fix();
        center.lat = 31; center.lon = 109.5;
        Place far = place("一门诊"), local = place("奉节县人民医院一门诊");
        Place other = place("奉节县中医院一门诊"), parking = place("一门诊停车场");
        for (Place p : Arrays.asList(far, local, other, parking, station, exit)) p.lat = center.lat;
        far.lon = 106.5; local.lon = 109.51; other.lon = 109.52; parking.lon = 109.501;
        List<Place> clinics = Arrays.asList(far, parking, other, local);
        PlaceRanking.rank(clinics, "一门诊", center);
        if (!clinics.equals(Arrays.asList(local, other, far, parking))) throw new AssertionError("local");
        if (PlaceRanking.needsLocalSearch(clinics,"一门诊",center)) throw new AssertionError("extra request");
        if (!PlaceRanking.needsLocalSearch(Arrays.asList(far,parking),"一门诊",center)) throw new AssertionError("fallback");
        if (PlaceRanking.needsLocalSearch(clinics,"一门诊",null)) throw new AssertionError("no pin");
        if (PlaceRanking.localMatch(parking,"一门诊",center)) throw new AssertionError("parking");
        if (!PlaceRanking.localMatch(local,"一门诊",center)) throw new AssertionError("clinic");
        center.lon = 106.5;
        PlaceRanking.rank(clinics,"一门诊",center);
        if (clinics.get(0) != far) throw new AssertionError("moved pin");
        station.lon = 116.38; exit.lon = 106.51;
        List<Place> stations = Arrays.asList(exit, station);
        PlaceRanking.rank(stations,"北京南站",center);
        if (stations.get(0) != station) throw new AssertionError("cross-city station");
        center.lon = 109.5;
        local.name = "奉节县中医院一门诊部";
        other.name = "奉节县人民医院第一门诊部";
        parking.name = "奉节县中医院一门诊部停车场";
        List<Place> realNames = Arrays.asList(parking, far, other, local);
        PlaceRanking.rank(realNames,"一门诊",center);
        if (!realNames.equals(Arrays.asList(local, other, far, parking))) throw new AssertionError("Fengjie");
        if (!PlaceRanking.localMatch(other,"一门诊",center)) throw new AssertionError("department");
        if (PlaceRanking.localMatch(parking,"一门诊",center)) throw new AssertionError("department parking");
        System.out.println("PlaceRanking: 17 checks passed");
    }
}
