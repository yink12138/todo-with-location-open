package cn.nearby.todo.demo;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import cn.nearby.todo.demo.RuleEngine.Place;
import cn.nearby.todo.demo.RuleEngine.Fix;

final class PlaceRanking {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static String normalize(String value) {
        if (value == null) return "";
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC);
        return WHITESPACE.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
    }

    static final int LOCAL_METRES = 10000;

    private static final Pattern BRANCH = Pattern.compile("[(][^()]+(?:店|支行|分行|营业部|分理处|储蓄所)[)]$");
    private static final Pattern MEDICAL = Pattern.compile("(?:医院|门诊|门诊部|卫生院)$");
    private static final Pattern CAMPUS = Pattern.compile("[^()]{0,10}(?:院区|分院|门诊部|院本部)");
    private static final Pattern CODE = Pattern.compile("[a-z]{2,}[0-9]{4,}");

    // Keep exact landmarks separate from branches. A courier depot ending in
    // “奉节站” is not a match for the railway station.
    private static boolean equivalent(Place p, String q, String name) {
        String type = p.poiType == null ? "" : p.poiType;
        String base = BRANCH.matcher(name).replaceFirst("");
        switch (q) {
            case "便利店": return type.startsWith("0602") || base.endsWith(q);
            case "超市": return type.startsWith("0604") || base.endsWith(q);
            case "药店": case "药房":
                return type.startsWith("090601") || base.endsWith("药店") || base.endsWith("药房");
            case "加油站": return type.startsWith("0101") || base.endsWith(q);
            case "停车场": return type.startsWith("1509") || name.endsWith(q);
            case "高铁站": case "火车站": return type.startsWith("1502") && name.endsWith("站");
            case "地铁站": return type.startsWith("1505") && name.endsWith("站)");
            case "kfc": q = "肯德基"; break;
        }
        if (q.endsWith("银行")) {
            if (type.startsWith("1603") || name.contains("自助") || name.contains("atm")) return false;
            String bank = q.equals("银行") ? q : q.replaceFirst("^中国(?=.+银行)", "");
            return base.endsWith(bank) || (base.contains(bank) &&
                    (base.endsWith("支行") || base.endsWith("分行") || base.endsWith("营业部")));
        }
        if (MEDICAL.matcher(q).find()) {
            if (name.endsWith(q) || (q.endsWith("门诊") && name.endsWith(q+"部"))) return true;
            int end = name.lastIndexOf(q);
            return end >= 0 && CAMPUS.matcher(name.substring(end+q.length()).replace("(","").replace(")","")).matches();
        }
        // Store qualifiers are significant for landmarks, but optional for brands.
        if (q.endsWith("站") || q.length()<2) return false;
        return base.equals(q) || (base.endsWith(q) && base.substring(0,base.length()-q.length()).matches("[a-z]+"));
    }

    private static final class Match {
        final int tier;
        final double distance;
        Match(Place p, String query, Fix origin) {
            String name = normalize(p.name);
            boolean exact = name.equals(query) || name.replace("(","").replace(")","").equals(query);
            double metres = origin == null ? Double.POSITIVE_INFINITY
                    : RuleEngine.distance(origin.lat, origin.lon, p.lat, p.lon);
            boolean related = origin != null && equivalent(p,query,name);
            if (metres <= LOCAL_METRES && (exact || related)) tier = 0;
            else if (exact) tier = 1;
            else tier = 2;
            distance = tier == 2 ? 0 : metres;
        }
    }

    static boolean needsLocalSearch(List<Place> places, String keyword, Fix origin) {
        String query = normalize(keyword);
        if (origin == null || query.length()<2 || CODE.matcher(query).find()) return false;
        for (Place p : places) {
            Match m = new Match(p,query,origin);
            if (m.tier == 0 || (m.tier == 1 && query.endsWith("站"))) return false;
        }
        return true;
    }

    static boolean localMatch(Place p, String keyword, Fix origin) {
        String query = normalize(keyword);
        return !query.isEmpty() && new Match(p,query,origin).tier == 0;
    }

    // Preserve fuzzy/alias results. Only reject a missing explicit alphanumeric identifier.
    static boolean matchesIdentifier(Place p, String keyword) {
        java.util.regex.Matcher ids = CODE.matcher(normalize(keyword));
        while (ids.find()) {
            if (!normalize(p.name).contains(ids.group()) && !normalize(p.address).contains(ids.group())) return false;
        }
        return true;
    }

    static void rank(List<Place> places, String keyword, Fix origin) {
        String query = normalize(keyword);
        if (query.isEmpty()) return;
        java.util.Map<Place,Match> scores = new java.util.IdentityHashMap<>();
        for (Place p : places) scores.put(p, new Match(p,query,origin));
        places.sort(Comparator.<Place>comparingInt(p -> scores.get(p).tier)
                .thenComparingDouble(p -> scores.get(p).distance));
    }
}
