package cn.nearby.todo.demo;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.text.TextUtils.TruncateAt;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import com.amap.api.maps.*;
import com.amap.api.maps.model.*;
import com.amap.api.services.core.*;
import com.amap.api.services.geocoder.*;
import static cn.nearby.todo.demo.RuleEngine.*;

/** Start from a fresh system fix, or an explicitly selected search result. */
public class MapPickActivity extends Activity {
    static final String INITIAL_PLACE="initialPlace";
    Place originalPlace;
    MapView mapView;AMap map;Pin pin;Button use,search,more;EditText keyword,pointName;FrameLayout root;
    TextView address,locationStatus,searchStatus;LinearLayout resultRows;ScrollView results;
    double lat=Double.NaN,lon=Double.NaN;String placeName="地图选点",placeAddress="";
    int lookup,searchGeneration,locationGeneration;boolean hasSelection,destroyed;
    Place anchoredPlace;LatLng commandedTarget;LocationProbe probe;Marker me;
    Fix pageOrigin;String pageKeyword="";int loadedPage,pageCount;boolean autoName,nameEdited;
    LinearLayout nearbyRows;final java.util.LinkedHashMap<String,Place> loaded=new java.util.LinkedHashMap<>();
    Button nearbyPoints;
    ScrollView nearbyDetails;
    final Handler main=new Handler(Looper.getMainLooper());
    final Runnable reverse=()->reverseGeocode(lat,lon,lookup);

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Store.State state=Store.get(this);
        if(!MapGateway.ready(this)){Toast.makeText(this,"请先在提醒设置中配置地图服务",Toast.LENGTH_LONG).show();finish();return;}
        try{MapsInitializer.updatePrivacyShow(this,true,true);MapsInitializer.updatePrivacyAgree(this,true);MapsInitializer.setApiKey(state.effectiveMapKey());MapGateway.initialize(this);}
        catch(Exception failure){Toast.makeText(this,"地图初始化失败，请检查 Key",Toast.LENGTH_LONG).show();finish();return;}
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        root=new FrameLayout(this);root.setFocusableInTouchMode(true);root.requestFocus();root.setBackgroundColor(0xffe5f2ff);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(0xffe5f2ff);
        getWindow().setNavigationBarColor(Color.WHITE);
        LinearLayout layout=column();
        root.addView(layout,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout stage=new FrameLayout(this);
        layout.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        mapView=new MapView(this);mapView.onCreate(saved);mapView.setVisibility(View.INVISIBLE);
        stage.addView(mapView,new FrameLayout.LayoutParams(-1,-1));
        pin=new Pin(this);pin.setVisibility(View.INVISIBLE);
        stage.addView(pin,new FrameLayout.LayoutParams(dp(36),dp(46),Gravity.CENTER));
        pin.setTranslationY(-dp(23));

        LinearLayout top=column();
        LinearLayout query=new LinearLayout(this);query.setGravity(Gravity.CENTER_VERTICAL);
        query.setBackground(round(Color.WHITE,22));query.setElevation(dp(4));
        Button back=textButton("〈");back.setTextColor(INK);back.setTextSize(20);back.setContentDescription("返回");
        back.setOnClickListener(v->onBackPressed());query.addView(back,slot(44,52));
        keyword=field("搜索地点、商家或地址",16,80);
        keyword.setOnFocusChangeListener((v,focus)->{if(focus)openSearch();});
        keyword.setOnClickListener(v->{openSearch();TextKeyboard.show(keyword);});
        query.addView(keyword,new LinearLayout.LayoutParams(0,dp(52),1));
        clear=textButton("×");clear.setContentDescription("清空搜索");clear.setTextColor(MUTED);
        clear.setVisibility(View.GONE);clear.setOnClickListener(v->{keyword.setText("");focusSearch();});
        query.addView(clear,slot(36,48));
        search=textButton("搜索");search.setTypeface(Typeface.DEFAULT_BOLD);
        search.setTextSize(14);search.setBackground(round(0xffeaf2ff,16));
        search.setOnClickListener(v->{if(keyword.length()==0)focusSearch();else search();});
        LinearLayout.LayoutParams searchParams=slot(58,40);searchParams.rightMargin=dp(6);
        query.addView(search,searchParams);top.addView(query);
        locationStatus=label("",14);locationStatus.setVisibility(View.GONE);locationStatus.setBackground(round(Color.WHITE,14));
        stage.addView(locationStatus,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        Button locate=chip("回到定位位置");locate.setSingleLine(true);locate.setTextColor(BLUE);
        locate.setOnClickListener(v->{
            hideKeyboard();locate();
        });
        FrameLayout.LayoutParams floatPos=new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,dp(48),Gravity.BOTTOM|Gravity.END);
        floatPos.setMargins(0,0,dp(16),dp(16));stage.addView(locate,floatPos);

        LinearLayout bottom=column();bottom.setBackground(round(Color.WHITE,23));bottom.setElevation(dp(6));
        pointName=field("输入地点名称",19,80);pointName.setTypeface(Typeface.DEFAULT_BOLD);
        pointName.setOnClickListener(v->TextKeyboard.show(pointName));
        pointName.setImeOptions(EditorInfo.IME_ACTION_DONE);pointName.setOnEditorActionListener((v,id,e)->{hideKeyboard();return true;});
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        Pin badge=new Pin(this);badge.setContentDescription(null);
        LinearLayout.LayoutParams badgeParams=slot(21,27);badgeParams.rightMargin=dp(9);
        heading.addView(badge,badgeParams);heading.addView(pointName,new LinearLayout.LayoutParams(0,dp(46),1));
        bottom.addView(heading,slot(-1,-2));
        address=label("",13);address.setPadding(dp(30),0,0,dp(12));address.setTextColor(MUTED);
        address.setMaxLines(2);address.setEllipsize(TruncateAt.END);address.setVisibility(View.GONE);bottom.addView(address);
        nearbyPoints=textButton("附近地点");nearbyPoints.setTextSize(14);nearbyPoints.setPadding(dp(30),0,0,0);
        nearbyPoints.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);nearbyPoints.setVisibility(View.GONE);
        nearbyPoints.setOnClickListener(v->{
            boolean open=nearbyDetails.getVisibility()!=View.VISIBLE;
            nearbyDetails.setVisibility(open?View.VISIBLE:View.GONE);
            nearbyPoints.setText(open?"收起附近地点":"附近地点");
        });
        bottom.addView(nearbyPoints,slot(-1,40));
        nearbyDetails=new ScrollView(this);nearbyDetails.setVisibility(View.GONE);
        nearbyRows=column();nearbyDetails.addView(nearbyRows);bottom.addView(nearbyDetails,slot(-1,132));
        use=textButton("确认选点");
        use.setTextColor(Color.WHITE);use.setTypeface(Typeface.DEFAULT_BOLD);use.setBackground(round(BLUE,24));
        use.setEnabled(false);use.setAlpha(.45f);use.setOnClickListener(v->confirm());
        LinearLayout.LayoutParams confirmParams=slot(-1,48);confirmParams.topMargin=dp(8);
        bottom.addView(use,confirmParams);layout.addView(bottom,slot(-1,-2));

        panel=column();panel.setBackgroundColor(0xfff5f8fc);panel.setVisibility(View.GONE);
        panel.setClickable(true);panel.setElevation(dp(8));root.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        searchStatus=label("",14);searchStatus.setTextColor(MUTED);searchStatus.setVisibility(View.GONE);panel.addView(searchStatus);
        results=new ScrollView(this);resultRows=column();results.addView(resultRows);results.setVisibility(View.GONE);
        panel.addView(results,new LinearLayout.LayoutParams(-1,0,1));
        more=textButton("加载更多地点");more.setVisibility(View.GONE);more.setOnClickListener(v->searchPage(true));panel.addView(more,slot(-1,48));
        top.setElevation(dp(10));root.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        top.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->panel.setPadding(dp(14),v.getHeight()+dp(6),dp(14),dp(8)));
        pointName.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){if(!autoName)nameEdited=true;placeName=s.toString().trim();use.setEnabled(hasSelection&&!placeName.isEmpty());use.setAlpha(use.isEnabled()?1:.45f);showAddress();}public void afterTextChanged(Editable e){}});
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());
                root.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            }
            return insets;
        });
        top.setPadding(dp(14),dp(10),dp(14),0);
        bottom.setPadding(dp(18),dp(8),dp(18),dp(12));
        setContentView(root);map=mapView.getMap();if(map==null){finish();return;}
        map.getUiSettings().setZoomControlsEnabled(false);map.getUiSettings().setCompassEnabled(false);
        map.setOnCameraChangeListener(new AMap.OnCameraChangeListener(){public void onCameraChange(CameraPosition position){}public void onCameraChangeFinish(CameraPosition position){
            if(!hasSelection||destroyed||position==null||position.target==null)return;
            LatLng p=position.target;if(commandedTarget!=null){if(distance(p.latitude,p.longitude,commandedTarget.latitude,commandedTarget.longitude)>2)return;commandedTarget=null;}
            if(anchoredPlace!=null&&distance(p.latitude,p.longitude,anchoredPlace.lat,anchoredPlace.lon)<1)return;
            if(distance(p.latitude,p.longitude,lat,lon)<.5)return;
            cancelProbe();anchoredPlace=null;select(p.latitude,p.longitude,"","");main.postDelayed(reverse,450);
        }});
        map.setOnPOIClickListener(poi->{
            if(poi==null||poi.getCoordinate()==null||searching())return;
            Place p=new Place();p.name=poi.getName();p.lat=poi.getCoordinate().latitude;p.lon=poi.getCoordinate().longitude;
            p.address="";choosePoi(p);reverseGeocode(lat,lon,lookup);
        });
        map.setOnMapTouchListener(event->{if(event.getActionMasked()==MotionEvent.ACTION_DOWN)commandedTarget=null;});
        map.setOnMapClickListener(p->{cancelProbe();anchoredPlace=null;commandedTarget=p;select(p.latitude,p.longitude,"","");map.moveCamera(CameraUpdateFactory.newLatLng(p));main.postDelayed(reverse,350);});
        TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){
            clearResults();clear.setVisibility(keyword.length()>0?View.VISIBLE:View.GONE);
            if(searching()&&keyword.getText().toString().trim().length()>0)main.postDelayed(suggest,500);
        }public void afterTextChanged(Editable e){}};
        keyword.addTextChangedListener(watcher);
        TextView.OnEditorActionListener enter=(v,action,event)->{if(action==EditorInfo.IME_ACTION_SEARCH||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_UP)){search();return true;}return false;};keyword.setOnEditorActionListener(enter);
        if(!restoreDestination())locate();
    }

    static final int BLUE=0xff2164ef,INK=0xff172e50,MUTED=0xff60738e;
    LinearLayout panel;
    Button clear;
    final Runnable suggest=()->{if(searching()&&keyword.length()>0)searchPage(false);};
    LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    LinearLayout.LayoutParams slot(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    android.graphics.drawable.GradientDrawable round(int color,int radius){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;
    }
    Button chip(String text){
        Button b=textButton(text);b.setTextSize(14);b.setTextColor(INK);b.setPadding(dp(16),0,dp(16),0);
        b.setBackground(round(Color.WHITE,24));b.setElevation(dp(3));return b;
    }
    EditText field(String hint,int size,int limit){
        EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextSize(size);
        e.setBackground(null);e.setPadding(0,0,0,0);e.setTextColor(INK);e.setHintTextColor(0xff8994a6);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);return e;
    }
    boolean searching(){return panel.getVisibility()==View.VISIBLE;}
    void openSearch(){panel.setVisibility(View.VISIBLE);clear.setVisibility(keyword.length()>0?View.VISIBLE:View.GONE);}
    void focusSearch(){
        openSearch();keyword.requestFocus();keyword.selectAll();
        TextKeyboard.show(keyword);
    }
    void hideKeyboard(){
        root.requestFocus();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    void closeSearch(){
        hideKeyboard();panel.setVisibility(View.GONE);clearResults();keyword.setText("");
    }
    @Override public void onBackPressed(){
        if(searching())closeSearch();
        else if(nearbyDetails.getVisibility()==View.VISIBLE)nearbyPoints.performClick();
        else super.onBackPressed();
    }

    private boolean restoreDestination(){
        String initial=getIntent().getStringExtra(INITIAL_PLACE);
        if(initial==null)return false;
        try{
            Place saved=Store.placeParse(new org.json.JSONObject(initial));
            Fix position=new Fix();
            position.lat=saved.lat;position.lon=saved.lon;position.system=saved.system;
            if(!Double.isFinite(position.lat)||!Double.isFinite(position.lon)||Math.abs(position.lat)>90||Math.abs(position.lon)>180)return false;
            if("WGS84".equals(position.system))position=Coordinates.convert(this,position);
            if(!MapGateway.validCenter(position))return false;
            Place displayed=new Place();
            displayed.lat=position.lat;displayed.lon=position.lon;
            displayed.name=saved.name;displayed.address=saved.address;
            choosePoi(displayed);
            originalPlace=saved;
            return true;
        }catch(org.json.JSONException invalid){return false;}
    }

    void locate(){
        clearResults();cancelProbe();hasSelection=false;placeAddress="";pointName.setText("");use.setEnabled(false);use.setAlpha(.45f);pin.setVisibility(View.INVISIBLE);clearNearbyPoints();anchoredPlace=null;lookup++;main.removeCallbacks(reverse);
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){showLocationStatus("");requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},12);return;}
        showLocationStatus("定位中…");
        int token=++locationGeneration;LocationProbe request=new LocationProbe(this);probe=request;
        request.start(raw->{if(destroyed||token!=locationGeneration)return;probe=null;
            if(raw==null){showLocationStatus("定位失败，请重试");return;}
            Fix gcj=Coordinates.convert(this,raw);if(gcj==null||!"GCJ02".equals(gcj.system)){showLocationStatus("定位失败，请重试");return;}
            AppJobs.run(()->{Store.State current=Store.get(this);if(current.realFix==null||raw.time>current.realFix.time){if(TrackingService.running&&current.wanted)Store.acceptFix(this,raw,gcj);else{current.realFix=raw;current.gcjFix=gcj;}}});
            showLocationStatus("");
            LatLng position=new LatLng(gcj.lat,gcj.lon);if(me!=null)me.remove();me=map.addMarker(new MarkerOptions().position(position).title("当前位置").icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)));
            commandedTarget=position;select(gcj.lat,gcj.lon,"当前位置","");map.moveCamera(CameraUpdateFactory.newLatLngZoom(position,16));main.postDelayed(reverse,250);
        },text->{},true);
    }
    void cancelProbe(){locationGeneration++;if(probe!=null){probe.cancel();probe=null;}}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code==12){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)locate();else showLocationStatus("未授权精确定位");}}
    void select(double latitude,double longitude,String name,String detail){
        originalPlace=null;
        main.removeCallbacks(reverse);lookup++;lat=latitude;lon=longitude;placeName=name;placeAddress=detail;hasSelection=true;nameEdited=false;autoName=true;pointName.setText(name);autoName=false;use.setEnabled(!name.isEmpty());use.setAlpha(use.isEnabled()?1:.45f);
        clearNearbyPoints();mapView.setVisibility(View.VISIBLE);pin.setVisibility(View.VISIBLE);showAddress();showLocationStatus("");
    }
    private void clearNearbyPoints(){
        nearbyRows.removeAllViews();
        nearbyDetails.setVisibility(View.GONE);
        nearbyDetails.scrollTo(0,0);
        nearbyPoints.setText("附近地点");
        nearbyPoints.setVisibility(View.GONE);
    }
    private void showAddress(){
        address.setText(placeAddress);
        address.setVisibility(placeAddress.isEmpty()?View.GONE:View.VISIBLE);
    }
    private String conciseAddress(String value){
        String compact=value.trim().replace(" ","");
        int first=compact.indexOf('省');
        int city=compact.indexOf('市');
        int start=first>=0?first+1:city>=0?city+1:0;
        if(start>0&&start<compact.length())compact=compact.substring(start);
        int subdistrict=compact.lastIndexOf("街道");
        if(subdistrict>=0&&subdistrict+2<compact.length())compact=compact.substring(subdistrict+2);
        int houseNumber=compact.indexOf('号');
        if(houseNumber>=0)compact=compact.substring(0,houseNumber+1);
        return compact.length()>18?compact.substring(0,18):compact;
    }
    private void showLocationStatus(String message){
        locationStatus.setText(message);
        locationStatus.setVisibility(message.isEmpty()?View.GONE:View.VISIBLE);
    }
    void search(){
        hideKeyboard();openSearch();if(loaded.isEmpty())searchPage(false);
    }
    void clearResults(){main.removeCallbacks(suggest);results.scrollTo(0,0);searchGeneration++;search.setEnabled(true);more.setEnabled(true);more.setVisibility(View.GONE);searchStatus.setVisibility(View.GONE);resultRows.removeAllViews();results.setVisibility(View.GONE);loaded.clear();loadedPage=0;}
    void choosePoi(Place place){
        cancelProbe();
        closeSearch();
        anchoredPlace=place;
        commandedTarget=new LatLng(place.lat,place.lon);
        select(place.lat,place.lon,place.name,place.address);
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(commandedTarget,17));
    }
    void searchPage(boolean append){
        if(!search.isEnabled())return;
        String text=keyword.getText().toString().trim();
        if(!append&&text.isEmpty()){searchStatus.setVisibility(View.VISIBLE);searchStatus.setText("请输入地点名称或地址");return;}
        if(append)hideKeyboard();
        if(!append){
            clearResults();
            // Snapshot the visible pin once so every page uses the same origin.
            pageOrigin=null;
            if(hasSelection){
                pageOrigin=new Fix();
                pageOrigin.lat=lat;pageOrigin.lon=lon;pageOrigin.system="GCJ02";
            }
            pageKeyword=text;
        }
        int page=append?loadedPage+1:1;
        Fix origin=pageOrigin;
        boolean hasOrigin=MapGateway.validCenter(origin);
        int token=++searchGeneration;search.setEnabled(false);more.setEnabled(false);searchStatus.setVisibility(View.VISIBLE);searchStatus.setText("正在搜索…");
        MapGateway.searchPage(this,pageKeyword,"",origin,page,false,result->runOnUiThread(()->{
            if(destroyed||token!=searchGeneration)return;search.setEnabled(true);more.setEnabled(true);searchStatus.setVisibility(View.VISIBLE);
            boolean empty=result.type.equals("EMPTY");
            if(!empty&&!result.type.equals("OK")){searchStatus.setText(result.detail);return;}
            if(empty&&append){more.setVisibility(View.GONE);searchStatus.setText("没有更多地点");return;}
            loadedPage=result.page;pageCount=result.pageCount;
            for(Place place:result.places){
                if(PlaceRanking.matchesIdentifier(place,pageKeyword))loaded.put(place.id,place);
            }
            if(loaded.isEmpty()&&!empty){
                searchStatus.setText("未找到匹配地点");
                more.setVisibility(loadedPage<pageCount?View.VISIBLE:View.GONE);
                return;
            }
            if(empty)searchStatus.setText("未找到地点");
            else renderResults(origin);
            if(!append&&hasOrigin&&PlaceRanking.needsLocalSearch(result.places,pageKeyword,origin)){
                more.setEnabled(false);
                // Do not block the first page or query again while the user is still typing.
                main.postDelayed(()->{
                    if(destroyed||token!=searchGeneration)return;
                    if(empty)searchStatus.setText("正在搜索附近…");
                    MapGateway.localKeyword(this,pageKeyword,origin,local->runOnUiThread(()->{
                        if(destroyed||token!=searchGeneration)return;
                        more.setEnabled(true);
                        int before=loaded.size();
                        for(Place p:local.places){
                            if(PlaceRanking.localMatch(p,pageKeyword,origin))loaded.putIfAbsent(p.id,p);
                        }
                        if(loaded.size()>before)renderResults(origin);
                        else if(empty)searchStatus.setText(local.code==1000?"未找到地点":local.detail);
                    }));
                },empty?0:500);
            }
        }));
    }
    private void renderResults(Fix origin){
        java.util.List<Place> ordered=new java.util.ArrayList<>(loaded.values());
        boolean hasOrigin=MapGateway.validCenter(origin);
        PlaceRanking.rank(ordered,pageKeyword,hasOrigin?origin:null);
        resultRows.removeAllViews();
        searchStatus.setVisibility(View.GONE);
        for(Place place:ordered){
            String distanceLabel=hasOrigin?TaskDistance.kilometres(distance(origin.lat,origin.lon,place.lat,place.lon)):"";
            Button row=placeRow(place,distanceLabel);
            LinearLayout.LayoutParams params=slot(-1,-2);params.topMargin=dp(8);
            resultRows.addView(row,params);
        }
        more.setVisibility(loadedPage<pageCount?View.VISIBLE:View.GONE);
        results.setVisibility(View.VISIBLE);
    }
    private Button placeRow(Place place,String distanceLabel){
        SpannableStringBuilder label=new SpannableStringBuilder(place.name);
        int titleEnd=label.length();
        label.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,titleEnd,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(!distanceLabel.isEmpty()){
            label.append("  ·  ").append(distanceLabel);
            label.setSpan(new android.text.style.ForegroundColorSpan(BLUE),titleEnd,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if(!place.address.isEmpty()){
            int start=label.length();
            label.append("\n").append(place.address);
            label.setSpan(new android.text.style.ForegroundColorSpan(MUTED),start,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if(label.length()>titleEnd)label.setSpan(new android.text.style.RelativeSizeSpan(.82f),titleEnd,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Button row=textButton("");
        row.setText(label);row.setTextColor(INK);row.setTextSize(16);row.setLineSpacing(dp(4),1);
        row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setSingleLine(false);row.setMaxLines(Integer.MAX_VALUE);
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x282164ef),round(Color.WHITE,16),null));
        row.setPadding(dp(15),dp(14),dp(15),dp(14));row.setOnClickListener(v->choosePoi(place));
        return row;
    }
    void reverseGeocode(double latitude,double longitude,int token){
        if(destroyed||!hasSelection)return;
        try{
            GeocodeSearch geocoder=new GeocodeSearch(this);geocoder.setOnGeocodeSearchListener(new GeocodeSearch.OnGeocodeSearchListener(){
                public void onGeocodeSearched(GeocodeResult result,int code){}
                public void onRegeocodeSearched(RegeocodeResult response,int code){runOnUiThread(()->{
                    if(destroyed||token!=lookup||code!=1000||response==null)return;RegeocodeAddress result=response.getRegeocodeAddress();if(result==null)return;
                    placeAddress=result.getFormatAddress()==null?"":result.getFormatAddress();
                    if(anchoredPlace==null&&!nameEdited&&!placeAddress.isEmpty()){autoName=true;pointName.setText(conciseAddress(placeAddress));autoName=false;placeName=pointName.getText().toString().trim();use.setEnabled(!placeName.isEmpty());use.setAlpha(use.isEnabled()?1:.45f);}
                    nearbyRows.removeAllViews();if(result.getPois()!=null){java.util.List<PoiItem> pois=new java.util.ArrayList<>(result.getPois());pois.removeIf(p->p.getLatLonPoint()==null);pois.sort(java.util.Comparator.comparingDouble(p->distance(latitude,longitude,p.getLatLonPoint().getLatitude(),p.getLatLonPoint().getLongitude())));for(PoiItem poi:pois){Place place=new Place();place.name=poi.getTitle();place.address=MapGateway.fullAddress(poi);place.lat=poi.getLatLonPoint().getLatitude();place.lon=poi.getLatLonPoint().getLongitude();place.system="GCJ02";place.domain="real";Button row=textButton(place.name+" · 距落点 "+TaskDistance.kilometres(distance(latitude,longitude,place.lat,place.lon)));row.setTextSize(13);row.setGravity(Gravity.START);row.setOnClickListener(v->choosePoi(place));nearbyRows.addView(row,new LinearLayout.LayoutParams(-1,-2));}}
                    nearbyPoints.setVisibility(nearbyRows.getChildCount()>0?View.VISIBLE:View.GONE);
                    showAddress();
                });}
            });RegeocodeQuery query=new RegeocodeQuery(new LatLonPoint(latitude,longitude),200,GeocodeSearch.AMAP);query.setExtensions("all");geocoder.getFromLocationAsyn(query);
        }catch(Exception ignored){/* The chosen coordinates remain usable when address lookup fails. */}
    }
    void confirm(){
        if(!hasSelection||!Double.isFinite(lat)||!Double.isFinite(lon))return;
        placeName=pointName.getText().toString().trim();
        if(placeName.isEmpty()){
            Toast.makeText(this,"请填写地点名称或选择附近地点",Toast.LENGTH_SHORT).show();
            return;
        }
        Place original=originalPlace;
        Intent data=new Intent().putExtra("name",placeName).putExtra("address",placeAddress)
                .putExtra("lat",original==null?lat:original.lat).putExtra("lon",original==null?lon:original.lon)
                .putExtra("system",original==null?"GCJ02":original.system);
        setResult(RESULT_OK,data);
        finish();
    }
    TextView label(String text,int size){TextView view=new TextView(this);view.setText(text);view.setTextSize(size);view.setTextColor(INK);view.setPadding(dp(8),dp(4),dp(8),dp(4));return view;}
    Button textButton(String text){Button button=new Button(this);button.setText(text);button.setTextColor(BLUE);button.setTextSize(16);button.setBackgroundColor(Color.TRANSPARENT);button.setAllCaps(false);button.setPadding(dp(8),dp(6),dp(8),dp(6));return button;}
    int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void onResume(){super.onResume();AlarmActivity.resumed(this);if(mapView!=null)mapView.onResume();}
    @Override protected void onPause(){AlarmActivity.paused(this);if(probe!=null){cancelProbe();showLocationStatus("");}if(mapView!=null)mapView.onPause();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;cancelProbe();searchGeneration++;lookup++;main.removeCallbacksAndMessages(null);if(mapView!=null)mapView.onDestroy();super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(mapView!=null)mapView.onSaveInstanceState(out);}
    static final class Pin extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path shape=new Path();
        Pin(android.content.Context context){
            super(context);setContentDescription("地图中心选点");
            shape.moveTo(18,45);shape.cubicTo(15,41,1,30,1,18);
            shape.cubicTo(1,-4,35,-4,35,18);
            shape.cubicTo(35,30,21,41,18,45);shape.close();
        }
        @Override protected void onDraw(Canvas canvas){
            canvas.save();canvas.scale(getWidth()/36f,getHeight()/46f);
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xffff7146);canvas.drawPath(shape,paint);
            paint.setColor(Color.WHITE);canvas.drawCircle(18,18,10.5f,paint);
            paint.setColor(0xffff7146);paint.setStrokeWidth(3);paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(13,18,17,22,paint);canvas.drawLine(17,22,23,14,paint);
            canvas.restore();
        }
    }
}
