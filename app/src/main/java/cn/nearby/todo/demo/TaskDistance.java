package cn.nearby.todo.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Display distance uses the same fresh coordinate system as arrival evaluation. */
final class TaskDistance {
    static String kilometres(Double metres) {
        if (metres == null || !Double.isFinite(metres) || metres < 0) return "";
        if (metres > 0 && metres < 1) return "不足 0.001 千米";
        // Preserve metre precision near a pin and round longer distances to 10 m.
        return BigDecimal.valueOf(metres).movePointLeft(3)
                .setScale(metres < 1000 ? 3 : 2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + " 千米";
    }

    static Double metres(Place target,Fix raw,Fix gcj,long now){
        if(target==null||!Double.isFinite(target.lat)||!Double.isFinite(target.lon)||Math.abs(target.lat)>90||Math.abs(target.lon)>180)return null;
        Fix fix="WGS84".equals(target.system)?raw:"GCJ02".equals(target.system)?gcj:null;
        if(!validFix(fix,now)||!target.system.equals(fix.system)||!target.domain.equals(fix.domain))return null;
        return distance(fix.lat,fix.lon,target.lat,target.lon);
    }
}
