package com.linemap;
import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;

public class TrackService extends Service implements LocationListener {
    public static boolean active=false;
    private LocationManager lm; private Store db; private long segment; private Location last;
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent i,int flags,int id){
        if(active)return START_NOT_STICKY;
        try{
            if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel("track","Ghi hành trình",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager.class).createNotificationChannel(ch);}
            PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"track"):new Notification.Builder(this);
            startForeground(1,b.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("LineMap đang ghi hành trình").setContentText("Mở ứng dụng để dừng ghi").setContentIntent(pi).setOngoing(true).build());
            db=new Store(this);segment=db.newSegment();lm=(LocationManager)getSystemService(LOCATION_SERVICE);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,5000,5,this);active=true;
        }catch(Exception e){active=false;stopSelf();}
        return START_NOT_STICKY;
    }
    public void onLocationChanged(Location l){
        if(l.hasAccuracy()&&l.getAccuracy()>50)return;
        if(last!=null){float dist=last.distanceTo(l);long dt=l.getElapsedRealtimeNanos()-last.getElapsedRealtimeNanos();if(dt<=0)return;
            if(dist/(dt/1e9)>100)return;
            if(dt>120000000000L)segment=db.newSegment();
            else if(dist<5)return;
        }
        db.point(segment,l.getLatitude(),l.getLongitude());last=l;
    }
    public void onProviderEnabled(String p){} public void onProviderDisabled(String p){} public void onStatusChanged(String p,int s,Bundle b){}
    public void onDestroy(){if(lm!=null)lm.removeUpdates(this);active=false;if(db!=null)db.close();stopForeground(true);super.onDestroy();}
}
