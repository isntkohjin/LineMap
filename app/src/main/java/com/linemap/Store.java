package com.linemap;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import org.json.*;

public class Store extends SQLiteOpenHelper {
    public Store(Context c){super(c,"linemap.db",null,1);}
    public void onCreate(SQLiteDatabase d){
        d.execSQL("CREATE TABLE points(id INTEGER PRIMARY KEY AUTOINCREMENT, segment INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL)");
        d.execSQL("CREATE TABLE places(id INTEGER PRIMARY KEY AUTOINCREMENT, lat REAL NOT NULL, lon REAL NOT NULL, name TEXT NOT NULL)");
    }
    public void onUpgrade(SQLiteDatabase d,int a,int b){}
    public long newSegment(){return System.currentTimeMillis();}
    public void point(long s,double lat,double lon){ContentValues v=new ContentValues();v.put("segment",s);v.put("lat",lat);v.put("lon",lon);getWritableDatabase().insertOrThrow("points",null,v);}
    public void place(double lat,double lon,String name){ContentValues v=new ContentValues();v.put("lat",lat);v.put("lon",lon);v.put("name",name);getWritableDatabase().insertOrThrow("places",null,v);}
    public void remove(long id){getWritableDatabase().delete("places","id=?",new String[]{""+id});}
    public JSONObject exportData() throws Exception {
        JSONObject root=new JSONObject();root.put("format",1);
        for(String table:new String[]{"points","places"}){
            JSONArray arr=new JSONArray();try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM "+table+" ORDER BY id",null)){
                while(c.moveToNext()){JSONObject o=new JSONObject();for(int i=0;i<c.getColumnCount();i++){
                    String k=c.getColumnName(i);if(k.equals("id"))continue;
                    if(k.equals("name"))o.put(k,c.getString(i));else if(k.equals("segment"))o.put(k,c.getLong(i));else o.put(k,c.getDouble(i));
                }arr.put(o);}
            }root.put(table,arr);
        }return root;
    }
    public void restore(JSONObject root) throws Exception {
        if(root.getInt("format")!=1)throw new Exception("Sai định dạng");
        SQLiteDatabase d=getWritableDatabase();d.beginTransaction();try{
            for(String table:new String[]{"points","places"}){
                JSONArray arr=root.getJSONArray(table);d.delete(table,null,null);
                for(int i=0;i<arr.length();i++){JSONObject o=arr.getJSONObject(i);double lat=o.getDouble("lat"),lon=o.getDouble("lon");
                    if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)throw new Exception("Tọa độ không hợp lệ");
                    ContentValues v=new ContentValues();v.put("lat",lat);v.put("lon",lon);
                    if(table.equals("points"))v.put("segment",o.getLong("segment"));else v.put("name",o.getString("name"));
                    d.insertOrThrow(table,null,v);
                }
            }d.setTransactionSuccessful();
        }finally{d.endTransaction();}
    }
}
