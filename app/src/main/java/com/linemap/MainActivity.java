package com.linemap;
import org.osmdroid.events.MapEventsReceiver;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.location.*;
import android.hardware.*;
import java.net.*;
import org.json.*;
import java.util.concurrent.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity implements LocationListener, SensorEventListener {
    LocationManager gps; SensorManager sensors; Marker me; Location current; boolean following=false, heading=false; float bearing=0; Button locate, direction; long lastSearch=0; boolean searching=false;
    final ExecutorService searchWorker=Executors.newSingleThreadExecutor();
    MapView map; Store db; LinearLayout bar; Button record, layers, theme; boolean lines=true, places=true, dark;
    ArrayList<Overlay> drawn=new ArrayList<>(); Handler handler=new Handler(Looper.getMainLooper()); long revision=-1;
    Runnable refresh=new Runnable(){public void run(){long n=count();if(n!=revision)render();record.setText(TrackService.active?"Dừng ghi":"Ghi đường");handler.postDelayed(this,5000);}};
    long count(){try(Cursor c=db.getReadableDatabase().rawQuery("SELECT (SELECT count(*) FROM points)+(SELECT count(*) FROM places)",null)){c.moveToFirst();return c.getLong(0);}}
    public void onCreate(Bundle b){super.onCreate(b);db=new Store(this);
        Configuration.getInstance().load(this,getSharedPreferences("osm",0));
        Configuration.getInstance().setUserAgentValue("LineMap/1.0 com.linemap");
        dark=getPreferences(0).getBoolean("dark",false);
        lines=getPreferences(0).getBoolean("lines",true);places=getPreferences(0).getBoolean("places",true);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);map=new MapView(this);map.setTileSource(new org.osmdroid.tileprovider.tilesource.XYTileSource("OSM France",0,19,256,".png",new String[]{"https://a.tile.openstreetmap.fr/osmfr/"},"© OpenStreetMap contributors"));map.setMultiTouchControls(true);
        map.getController().setZoom(14.0);map.getController().setCenter(new GeoPoint(13.53,108.35));
        root.addView(map,new LinearLayout.LayoutParams(-1,0,1));
        bar=new LinearLayout(this);bar.setOrientation(1);root.addView(bar);
        LinearLayout nav=new LinearLayout(this);bar.addView(nav);locate=button(nav,"◎ Vị trí",()->centerMe());direction=button(nav,"➤ Hướng đi",()->toggleHeading());button(nav,"⌕ Tìm kiếm",()->searchDialog());
        LinearLayout row=new LinearLayout(this);bar.addView(row);record=button(row,"Ghi đường",()->toggle());
        layers=button(row,"Hiện/ẩn",()->layerDialog());
        LinearLayout row2=new LinearLayout(this);bar.addView(row2);button(row2,"Sao lưu",()->file(true));button(row2,"Khôi phục",()->file(false));theme=button(row2,"AMOLED",()->{dark=!dark;getPreferences(0).edit().putBoolean("dark",dark).apply();appearance();});
        setContentView(root);appearance();
        CopyrightOverlay credit=new CopyrightOverlay(this);map.getOverlays().add(credit);
        map.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver(){
            public boolean singleTapConfirmedHelper(GeoPoint p){select(p);return true;}
            public boolean longPressHelper(GeoPoint p){select(p);return true;}
        }));render();
        gps=(LocationManager)getSystemService(LOCATION_SERVICE); sensors=(SensorManager)getSystemService(SENSOR_SERVICE);
        map.addMapListener(new org.osmdroid.events.MapListener(){public boolean onScroll(org.osmdroid.events.ScrollEvent e){if(!movingCamera){following=false;heading=false;map.setMapOrientation(0);navState();}return false;}public boolean onZoom(org.osmdroid.events.ZoomEvent e){return false;}});
    }
    Button button(LinearLayout r,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);r.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());return b;}
    void appearance(){bar.setBackgroundColor(dark?0xff000000:0xffeeeeee);for(int i=0;i<bar.getChildCount();i++){LinearLayout r=(LinearLayout)bar.getChildAt(i);for(int j=0;j<r.getChildCount();j++){Button b=(Button)r.getChildAt(j);b.setBackgroundColor(dark?0xff151515:0xffeeeeee);b.setTextColor(dark?0xffffffff:0xff111111);}}
        theme.setText(dark?"Sáng":"AMOLED");
        if(dark){ColorMatrix m=new ColorMatrix(new float[]{-0.75f,0,0,0,190,0,-0.75f,0,0,190,0,0,-0.75f,0,190,0,0,0,1,0});map.getOverlayManager().getTilesOverlay().setColorFilter(new ColorMatrixColorFilter(m));}
        else map.getOverlayManager().getTilesOverlay().setColorFilter(null);map.invalidate();
    }
    boolean movingCamera=false;
    void navState(){locate.setText(following?"◎ Đang theo":"◎ Vị trí");direction.setText(heading?"➤ Tắt hướng":"➤ Hướng đi");}
    void centerMe(){
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},2);return;}
        if(!gps.isProviderEnabled(LocationManager.GPS_PROVIDER)){toast("Hãy bật GPS");return;}
        following=true;navState();if(current!=null)moveToMe(true);else toast("Đang chờ GPS");
    }
    void toggleHeading(){if(heading){heading=false;map.setMapOrientation(0);navState();return;}heading=true;centerMe();if(!following){heading=false;navState();}else{map.setMapOrientation(-bearing);navState();}}
    void moveToMe(boolean zoom){if(current==null)return;movingCamera=true;try{if(zoom&&map.getZoomLevelDouble()<15)map.getController().setZoom(16.0);map.getController().setCenter(new GeoPoint(current.getLatitude(),current.getLongitude()));}finally{movingCamera=false;}}
    void startLocation(){if(gps==null||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;try{gps.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000,2,this);Location l=gps.getLastKnownLocation(LocationManager.GPS_PROVIDER);if(l!=null&&System.currentTimeMillis()-l.getTime()<120000)onLocationChanged(l);}catch(Exception e){toast("Không thể lấy vị trí");}}
    public void onLocationChanged(Location l){current=l;if(me==null){me=new Marker(map);me.setAnchor(Marker.ANCHOR_CENTER,Marker.ANCHOR_CENTER);me.setIcon(locationDot());me.setTitle("Vị trí của bạn");map.getOverlays().add(me);}me.setPosition(new GeoPoint(l.getLatitude(),l.getLongitude()));if(l.hasBearing()&&l.getSpeed()>1)bearing=l.getBearing();if(following)moveToMe(false);if(heading)map.setMapOrientation(-bearing);map.invalidate();}
    android.graphics.drawable.Drawable locationDot(){int n=(int)(28*getResources().getDisplayMetrics().density);Bitmap b=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(1);p.setColor(0xffffffff);c.drawCircle(n/2f,n/2f,n*.48f,p);p.setColor(0xff287cff);c.drawCircle(n/2f,n/2f,n*.35f,p);return new android.graphics.drawable.BitmapDrawable(getResources(),b);}
    public void onProviderEnabled(String p){} public void onProviderDisabled(String p){} public void onStatusChanged(String p,int s,Bundle b){}
    public void onAccuracyChanged(Sensor s,int a){}
    public void onSensorChanged(SensorEvent e){if(e.sensor.getType()==Sensor.TYPE_ROTATION_VECTOR){float[] m=new float[9],o=new float[3];SensorManager.getRotationMatrixFromVector(m,e.values);SensorManager.getOrientation(m,o);if(current==null||!current.hasSpeed()||current.getSpeed()<=1){bearing=(float)((Math.toDegrees(o[0])+360)%360);if(heading)map.setMapOrientation(-bearing);}}}
    void searchDialog(){EditText q=new EditText(this);q.setSingleLine(true);q.setHint("Tên địa điểm hoặc địa chỉ");new AlertDialog.Builder(this).setTitle("Tìm địa điểm").setView(q).setNegativeButton("Hủy",null).setPositiveButton("Tìm",(d,w)->{String text=q.getText().toString().trim();if(!text.isEmpty())search(text);}).show();}
    void search(String q){if(searching||System.currentTimeMillis()-lastSearch<1100){toast("Vui lòng chờ một chút");return;}searching=true;lastSearch=System.currentTimeMillis();toast("Đang tìm...");
        searchWorker.execute(()->{try{if(!Geocoder.isPresent())throw new IOException("No geocoder");Geocoder geocoder=new Geocoder(this,new Locale("vi","VN"));List<Address> a=geocoder.getFromLocationName(q,8);if(a==null)a=Collections.emptyList();String[] names=new String[a.size()];double[] lat=new double[a.size()],lon=new double[a.size()];for(int i=0;i<a.size();i++){Address o=a.get(i);StringBuilder label=new StringBuilder();for(int j=0;j<=o.getMaxAddressLineIndex();j++){if(o.getAddressLine(j)!=null){if(label.length()>0)label.append(", ");label.append(o.getAddressLine(j));}}names[i]=label.length()>0?label.toString():q;lat[i]=o.getLatitude();lon[i]=o.getLongitude();}runOnUiThread(()->{searching=false;if(isFinishing()||isDestroyed())return;if(names.length==0){toast("Không tìm thấy địa điểm");return;}new AlertDialog.Builder(this).setTitle("Kết quả tìm kiếm").setItems(names,(d,i)->{following=false;heading=false;map.setMapOrientation(0);navState();movingCamera=true;try{map.getController().setZoom(16.0);map.getController().setCenter(new GeoPoint(lat[i],lon[i]));}finally{movingCamera=false;}new AlertDialog.Builder(this).setTitle("Địa điểm").setMessage(names[i]).setPositiveButton("✓ Đã tới",(x,y)->{db.place(lat[i],lon[i],names[i]);places=true;saveLayers();render();}).setNegativeButton("Đóng",null).show();}).show();});}catch(Exception e){runOnUiThread(()->{searching=false;if(!isDestroyed())toast("Không tìm được địa điểm. Kiểm tra Internet.");});}});
    }
    void toggle(){if(TrackService.active){stopService(new Intent(this,TrackService.class));record.setText("Ghi đường");return;}
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},1);return;}startTrack();}
    void startTrack(){LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){toast("Hãy bật GPS trước");return;}
        Intent i=new Intent(this,TrackService.class);try{if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);record.setText("Dừng ghi");}catch(Exception e){toast("Không thể bắt đầu GPS");}}
    public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==2){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED){startLocation();centerMe();}else toast("Cần quyền vị trí chính xác");return;}if(r==1&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)startTrack();else if(r==1)toast("Cần cấp vị trí chính xác");}
    void select(GeoPoint p){new AlertDialog.Builder(this).setTitle("Địa điểm").setMessage(String.format(Locale.US,"%.5f, %.5f",p.getLatitude(),p.getLongitude())).setPositiveButton("✓ Đã tới",(d,w)->{
        EditText name=new EditText(this);name.setHint("Tên địa điểm (không bắt buộc)");new AlertDialog.Builder(this).setTitle("Lưu địa điểm").setView(name).setPositiveButton("Lưu",(a,b)->{String s=name.getText().toString().trim();db.place(p.getLatitude(),p.getLongitude(),s.isEmpty()?"Đã tới":s);places=true;saveLayers();render();}).setNegativeButton("Hủy",null).show();
    }).setNegativeButton("Hủy",null).show();}
    void layerDialog(){boolean[] checked={lines,places};new AlertDialog.Builder(this).setTitle("Lớp hiển thị").setMultiChoiceItems(new String[]{"Đường đã đi","Địa điểm đã tới"},checked,(d,w,v)->checked[w]=v).setPositiveButton("Áp dụng",(d,w)->{lines=checked[0];places=checked[1];saveLayers();render();}).show();}
    void saveLayers(){getPreferences(0).edit().putBoolean("lines",lines).putBoolean("places",places).apply();}
    void render(){map.getOverlays().removeAll(drawn);drawn.clear();
        if(lines){try(Cursor c=db.getReadableDatabase().rawQuery("SELECT segment,lat,lon FROM points ORDER BY segment,id",null)){
            long prev=Long.MIN_VALUE;ArrayList<GeoPoint> pts=new ArrayList<>();while(c.moveToNext()){long s=c.getLong(0);if(s!=prev){line(pts);pts.clear();prev=s;}pts.add(new GeoPoint(c.getDouble(1),c.getDouble(2)));}line(pts);
        }}
        if(places){try(Cursor c=db.getReadableDatabase().rawQuery("SELECT id,lat,lon,name FROM places",null)){while(c.moveToNext()){
            long id=c.getLong(0);String name=c.getString(3);Marker m=new Marker(map);m.setPosition(new GeoPoint(c.getDouble(1),c.getDouble(2)));m.setTitle(name);m.setAnchor(Marker.ANCHOR_CENTER,Marker.ANCHOR_CENTER);m.setIcon(tick());
            m.setOnMarkerClickListener((marker,view)->{new AlertDialog.Builder(this).setTitle(name).setMessage("✓ Đã tới").setPositiveButton("Đóng",null).setNegativeButton("Bỏ đánh dấu",(d,w)->{db.remove(id);render();}).show();return true;});map.getOverlays().add(m);drawn.add(m);
        }}}
        revision=count();map.invalidate();
    }
    void line(ArrayList<GeoPoint> pts){if(pts.size()<2)return;Polyline l=new Polyline();l.setPoints(new ArrayList<>(pts));l.getOutlinePaint().setColor(0xff287cff);l.getOutlinePaint().setStrokeWidth(7);map.getOverlays().add(l);drawn.add(l);}
    android.graphics.drawable.Drawable tick(){int n=(int)(36*getResources().getDisplayMetrics().density);Bitmap b=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(1);p.setColor(0xffffffff);c.drawCircle(n/2f,n/2f,n*.49f,p);p.setColor(0xff20a34a);c.drawCircle(n/2f,n/2f,n*.43f,p);p.setColor(0xffffffff);p.setStrokeWidth(n*.09f);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(n*.27f,n*.51f,n*.43f,n*.67f,p);c.drawLine(n*.43f,n*.67f,n*.74f,n*.33f,p);return new android.graphics.drawable.BitmapDrawable(getResources(),b);}
    void file(boolean backup){if(!backup&&TrackService.active){toast("Dừng ghi trước khi khôi phục");return;}Intent i=new Intent(backup?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(backup?"application/json":"*/*");if(backup)i.putExtra(Intent.EXTRA_TITLE,"LineMap-backup-"+System.currentTimeMillis()+".linemap");try{startActivityForResult(i,backup?10:11);}catch(Exception e){toast("Không mở được trình chọn file");}}
    protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;android.net.Uri uri=data.getData();
        if(r==10){try(OutputStream out=getContentResolver().openOutputStream(uri)){out.write(db.exportData().toString().getBytes("UTF-8"));toast("Đã sao lưu");}catch(Exception e){toast("Lỗi sao lưu");}}
        if(r==11)new AlertDialog.Builder(this).setTitle("Khôi phục dữ liệu?").setMessage("Dữ liệu đường đi và địa điểm hiện tại sẽ bị thay thế.").setNegativeButton("Hủy",null).setPositiveButton("Khôi phục",(d,w)->{try(InputStream in=getContentResolver().openInputStream(uri)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);db.restore(new JSONObject(out.toString("UTF-8")));render();toast("Đã khôi phục");}catch(Exception e){toast("File sao lưu không hợp lệ");}}).show();
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    protected void onResume(){super.onResume();map.onResume();startLocation();if(sensors!=null){Sensor s=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);if(s!=null)sensors.registerListener(this,s,SensorManager.SENSOR_DELAY_UI);}handler.post(refresh);}
    protected void onPause(){handler.removeCallbacks(refresh);if(gps!=null)gps.removeUpdates(this);if(sensors!=null)sensors.unregisterListener(this);map.onPause();super.onPause();}
    protected void onDestroy(){searchWorker.shutdownNow();map.onDetach();db.close();super.onDestroy();}
}
