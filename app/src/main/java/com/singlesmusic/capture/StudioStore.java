package com.singlesmusic.capture;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.*;
import java.util.*;
/** Private metadata only: never modifies the original recorded file. */
final class StudioStore {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("creator_studio",0);}
    private static String key(String kind,Uri uri){return kind+":"+uri.toString();}
    static boolean favorite(Context c,Uri u){return prefs(c).getBoolean(key("favorite",u),false);}
    static void favorite(Context c,Uri u,boolean value){prefs(c).edit().putBoolean(key("favorite",u),value).apply();}
    static String note(Context c,Uri u){return prefs(c).getString(key("note",u),"");}
    static void note(Context c,Uri u,String value){prefs(c).edit().putString(key("note",u),value).apply();}
    static final class Marker {
        final long ms;final String name;
        Marker(long ms,String name){this.ms=Math.max(0,ms);this.name=name;}
    }
    static List<Marker> markers(Context c,Uri u){
        ArrayList<Marker> result=new ArrayList<>();
        try{JSONArray a=new JSONArray(prefs(c).getString(key("markers",u),"[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);result.add(new Marker(o.getLong("ms"),o.optString("name","Moment")));}}catch(JSONException ignored){}
        result.sort(Comparator.comparingLong(m->m.ms));return result;
    }
    static void saveMarkers(Context c,Uri u,List<Marker> markers){
        JSONArray a=new JSONArray();
        for(Marker m:markers)try{a.put(new JSONObject().put("ms",m.ms).put("name",m.name));}catch(JSONException ignored){}
        prefs(c).edit().putString(key("markers",u),a.toString()).apply();
    }
    static void clear(Context c,Uri u){prefs(c).edit().remove(key("markers",u)).remove(key("note",u)).remove(key("favorite",u)).apply();}
    static String[] names(Context c){TreeSet<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);for(String k:prefs(c).getAll().keySet())if(k.startsWith("profile:"))names.add(k.substring(8));return names.toArray(new String[0]);}
    static void saveProfile(Context c,String name,Config cfg)throws JSONException{
        JSONObject a=new JSONObject().put("resolution",cfg.resolution).put("fps",cfg.fps).put("mbps",cfg.mbps).put("audio",cfg.audio).put("channels",cfg.channels).put("audioKbps",cfg.audioKbps).put("countdown",cfg.countdown).put("orientation",cfg.orientation).put("limit",cfg.limit).put("strict",cfg.strict).put("boost",cfg.qualityBoost).put("hevc",cfg.hevc).put("floating",cfg.floating).put("lock",cfg.stopOnLock);
        prefs(c).edit().putString("profile:"+name,a.toString()).apply();
    }
    static Config loadProfile(Context c,String name)throws JSONException{
        JSONObject a=new JSONObject(prefs(c).getString("profile:"+name,"{}"));Config cfg=Config.read(c);
        cfg.resolution=a.getInt("resolution");cfg.fps=a.getInt("fps");cfg.mbps=a.getInt("mbps");cfg.audio=a.getInt("audio");cfg.channels=a.getInt("channels");cfg.audioKbps=a.getInt("audioKbps");cfg.countdown=a.getInt("countdown");cfg.orientation=a.getInt("orientation");cfg.limit=a.getInt("limit");cfg.strict=a.getBoolean("strict");cfg.qualityBoost=a.getBoolean("boost");cfg.hevc=a.getBoolean("hevc");cfg.floating=a.getBoolean("floating");cfg.stopOnLock=a.getBoolean("lock");return cfg;
    }
    static void deleteProfile(Context c,String name){prefs(c).edit().remove("profile:"+name).apply();}
}
