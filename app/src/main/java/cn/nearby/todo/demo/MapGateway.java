package cn.nearby.todo.demo;

import android.content.*;
import android.os.*;
import com.amap.api.location.*;
import com.amap.api.services.core.*;
import com.amap.api.services.poisearch.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static cn.nearby.todo.demo.RuleEngine.*;

final class MapGateway {
    static class Result {
        final String type,detail;final int code;final List<Place> places;
        final int page,pageCount;
        Result(String type,String detail,int code,List<Place> places){this(type,detail,code,places,1,1);}
        Result(String type,String detail,int code,List<Place> places,int page,int pageCount){this.type=type;this.detail=detail;this.code=code;this.places=places;this.page=page;this.pageCount=pageCount;}
    }
    interface Callback {void done(Result result);}
    private static String initializedKey="";
    static final java.util.concurrent.atomic.AtomicLong searchRequests=new java.util.concurrent.atomic.AtomicLong();
    static boolean ready(Context c){Store.State s=Store.get(c);return s.consent&&!s.effectiveMapKey().isEmpty();}
    static synchronized void initialize(Context c){
        Store.State s=Store.get(c);
        if(!ready(c))throw new IllegalStateException("请配置高德 Android Key 并同意服务");
        if(s.effectiveMapKey().equals(initializedKey))return;
        AMapLocationClient.updatePrivacyShow(c,true,true);AMapLocationClient.updatePrivacyAgree(c,true);AMapLocationClient.setApiKey(s.effectiveMapKey());
        ServiceSettings.updatePrivacyShow(c,true,true);ServiceSettings.updatePrivacyAgree(c,true);ServiceSettings settings=ServiceSettings.getInstance();settings.setApiKey(s.effectiveMapKey());settings.setProtocol(ServiceSettings.HTTPS);settings.setConnectionTimeOut(10000);settings.setSoTimeOut(10000);
        initializedKey=s.effectiveMapKey();
    }
    static String classify(int code){
        if(code==1001||code==1002||code==1006||code==1007||code==1008||code==1009||code==1012||code==1013)return "AUTH";
        if(code==1004||code==1005||code==1010)return "QUOTA";
        if(code==1102||code==1103||code==1802||code==1803||code==1804||code==1806||code==1902)return "NETWORK";
        return "OTHER";
    }
    static String detail(String type,int code){
        if(type.equals("AUTH"))return "地图鉴权失败，请核对 Key、包名与当前签名（"+code+"）";
        if(type.equals("QUOTA"))return "地图额度或频率受限，请稍后手动重试（"+code+"）";
        if(type.equals("NETWORK"))return "地图连接失败，请检查网络（"+code+"）";
        return "地图服务暂不可用（"+code+"）";
    }
    static void search(Context c,String keyword,String city,Fix center,Callback callback){
        searchPage(c,keyword,city,center,1,center!=null&&keyword.isEmpty(),callback);
    }
    static boolean validCenter(Fix center){return center!=null&&"GCJ02".equals(center.system)&&Double.isFinite(center.lat)&&Double.isFinite(center.lon)&&Math.abs(center.lat)<=90&&Math.abs(center.lon)<=180;}
    static String fullAddress(PoiItem item){LinkedHashSet<String> parts=new LinkedHashSet<>();for(String part:new String[]{item.getProvinceName(),item.getCityName(),item.getAdName(),item.getSnippet()})if(part!=null&&!part.trim().isEmpty())parts.add(part.trim());return String.join(" ",parts);}
    static void searchPage(Context c,String keyword,String city,Fix center,int page,boolean nearby,Callback callback){
        request(c,keyword,city,center,page,nearby,nearby?2000:0,callback);
    }
    static void localKeyword(Context c,String keyword,Fix center,Callback callback){
        request(c,keyword,"",center,1,false,PlaceRanking.LOCAL_METRES,callback);
    }
    private static void request(Context c,String keyword,String city,Fix center,int page,boolean nearby,int radius,Callback callback){
        Context app=c.getApplicationContext();
        if(!ready(app)){callback.done(new Result("AUTH","尚未配置或同意高德服务",0,Collections.emptyList()));return;}
        Handler main=new Handler(Looper.getMainLooper());AtomicBoolean done=new AtomicBoolean();
        java.util.function.Consumer<Result> finish=result->{if(done.compareAndSet(false,true))AppJobs.run(()->callback.done(result));};
        main.postDelayed(()->finish.accept(new Result("NETWORK","地图请求超时，请稍后重试",1802,Collections.emptyList())),CandidatePolicy.TIMEOUT);
        main.post(()->{
            try{
                initialize(app);
                if(radius>0&&!validCenter(center)){finish.accept(new Result("OTHER","请先取得新位置",0,Collections.emptyList()));return;}
                PoiSearch.Query query=new PoiSearch.Query(nearby?"":keyword,nearby?"060400|060200":"",city);
                if(!nearby)query.setCityLimit(!city.isEmpty());
                query.setPageNum(Math.max(1,page));query.setPageSize(30);query.setExtensions("all");
                // Keep the pin as a location hint, but only sort explicit nearby searches by distance.
                query.setDistanceSort(radius>0);
                if(validCenter(center)){query.setLocation(new LatLonPoint(center.lat,center.lon));query.setSpecial(false);}
                PoiSearch search=new PoiSearch(app,query);
                if(radius>0)search.setBound(new PoiSearch.SearchBound(new LatLonPoint(center.lat,center.lon),radius,true));
                search.setOnPoiSearchListener(new PoiSearch.OnPoiSearchListener(){
                    public void onPoiSearched(PoiResult response,int code){
                        if(code!=1000||response==null){String type=classify(code);finish.accept(new Result(type,detail(type,code),code,Collections.emptyList()));return;}
                        List<Place> places=new ArrayList<>();long fetched=System.currentTimeMillis();
                        if(response.getPois()!=null)for(PoiItem item:response.getPois()){
                            if(item.getLatLonPoint()==null)continue;
                            Place p=new Place();p.poiType=item.getTypeCode();p.name=item.getTitle();p.address=fullAddress(item);p.lat=item.getLatLonPoint().getLatitude();p.lon=item.getLatLonPoint().getLongitude();String poiId=item.getPoiId();p.id="amap-"+(poiId==null||poiId.isEmpty()?p.lat+":"+p.lon+":"+p.name:poiId);p.system="GCJ02";p.domain="real";p.category=nearby?"market":"";p.fetchedAt=fetched;places.add(p);
                        }
                        if(nearby&&validCenter(center))places.sort(Comparator.comparingDouble(p->distance(center.lat,center.lon,p.lat,p.lon)));
                        finish.accept(new Result(places.isEmpty()?"EMPTY":"OK",places.isEmpty()?"本次没有找到匹配地点":"",1000,places,Math.max(1,page),Math.max(1,response.getPageCount())));
                    }
                    public void onPoiItemSearched(PoiItem item,int code){}
                });
                searchRequests.incrementAndGet();search.searchPOIAsyn();
            }catch(AMapException failure){int code=failure.getErrorCode();String type=classify(code);finish.accept(new Result(type,detail(type,code),code,Collections.emptyList()));}
            catch(Exception failure){finish.accept(new Result("OTHER","地图初始化失败，请检查配置",0,Collections.emptyList()));}
        });
    }
}
