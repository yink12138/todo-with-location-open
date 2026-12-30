package cn.nearby.todo.demo;

import android.content.Context;
import com.amap.api.location.CoordinateConverter;
import com.amap.api.location.DPoint;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Official SDK coordinate math, separate from online POI search and its Key. */
final class Coordinates {
    static Fix convert(Context context,Fix raw){
        if(raw==null||!"WGS84".equals(raw.system)||!Store.get(context).consent)return null;
        try{
            DPoint point=new CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS).coord(new DPoint(raw.lat,raw.lon)).convert();
            Fix converted=new Fix();converted.lat=point.getLatitude();converted.lon=point.getLongitude();converted.accuracy=raw.accuracy;converted.time=raw.time;converted.domain=raw.domain;converted.system="GCJ02";return converted;
        }catch(Exception failure){return null;}
    }
}
