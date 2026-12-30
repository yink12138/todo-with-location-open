package cn.nearby.todo.demo;

import android.content.Context;
import java.util.*;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Foreground, user-requested place picking only. Never refresh from a location tick. */
final class NearbyPlaces {
    static int page,pageCount;static Fix origin;static String queryKey="";static boolean loadingMore;
    static boolean hasMore(Context c){return !loadingMore&&origin!=null&&page<pageCount&&Store.get(c).key.equals(queryKey);}
    static String more(Context c){
        Context app=c.getApplicationContext();if(!hasMore(app))return "本次结果已全部加载，请刷新以重新查找";loadingMore=true;int next=page+1;Fix center=origin;String key=queryKey;
        MapGateway.searchPage(app,"","",center,next,true,result->{loadingMore=false;Store.State s=Store.get(app);if(!key.equals(s.key)||origin!=center)return;
            if(result.type.equals("OK")){page=result.page;pageCount=result.pageCount;Set<String> ids=new HashSet<>();for(Place p:s.places)ids.add(p.id);for(Place p:result.places)if(ids.add(p.id))s.places.add(p);}else if(result.type.equals("EMPTY"))pageCount=page;
            else s.cache.error=result.detail;Store.save(app);
        });return "正在加载更多附近店铺";
    }
    static String refresh(Context context,boolean manual){
        Context app=context.getApplicationContext();Store.State state=Store.get(app);long now=System.currentTimeMillis();
        if(!manual)return "";
        if(!MapGateway.ready(app)){
            state.cache.result="NOT_CONFIGURED";state.cache.error="请先填写高德 Android Key，并同意地图服务";Store.save(app);return state.cache.error;
        }
        if(state.cache.inFlight)return "正在刷新，请等待本次结果";
        long wait=state.cache.retryAfter(now,manual);
        if(wait>0)return "请在 "+((wait+999)/1000)+" 秒后重试";
        Fix center=state.realFix,gcj=state.gcjFix;
        if(!validFix(center,now)||!validFix(gcj,now)||!"GCJ02".equals(gcj.system)){
            state.cache.result="WAIT_LOCATION";state.cache.error="等待当前位置，请重新点击刷新";Store.save(app);return state.cache.error;
        }
        if(!state.cache.due(now,center.lat,center.lon,manual))return "";
        long token=state.cache.begin(now);String key=state.key;state.cache.error="";Store.save(app);
        MapGateway.search(app,"","",gcj,result->{
            synchronized(Store.class){
                Store.State current=Store.get(app);
                if(current!=state||!current.cache.accepts(token)||!MapGateway.ready(app)||!current.key.equals(key))return;
                current.cache.finish(token,System.currentTimeMillis(),center.lat,center.lon,result.type,result.detail);
                if(result.type.equals("OK")||result.type.equals("EMPTY")){
                    page=result.page;pageCount=result.pageCount;origin=gcj;queryKey=key;
                    current.places.removeIf(p->p.category.equals("market"));
                    current.places.addAll(result.places);
                }
                Store.save(app);
            }
        });
        return "正在查找附近超市和便利店";
    }
}
