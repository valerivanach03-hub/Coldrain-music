package com.coldrain.music;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class PlaylistStore {
    private final SharedPreferences prefs;
    private final LinkedHashMap<String,ArrayList<String>> data=new LinkedHashMap<>();
    PlaylistStore(Context c){prefs=c.getSharedPreferences("playlists",Context.MODE_PRIVATE);try{JSONArray a=new JSONArray(prefs.getString("items","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);JSONArray list=o.getJSONArray("tracks");ArrayList<String> uris=new ArrayList<>();for(int j=0;j<list.length();j++)uris.add(list.getString(j));data.put(o.getString("name"),uris);}}catch(JSONException ignored){}}
    ArrayList<String> names(){return new ArrayList<>(data.keySet());}
    ArrayList<String> get(String name){ArrayList<String> v=data.get(name);return v==null?new ArrayList<>():new ArrayList<>(v);}
    boolean create(String name){if(name.isEmpty()||name.length()>80)return false;for(String n:data.keySet())if(n.equalsIgnoreCase(name))return false;data.put(name,new ArrayList<>());save();return true;}
    void add(String name,String uri){ArrayList<String> v=data.get(name);if(v!=null&&!v.contains(uri)){v.add(uri);save();}}
    void remove(String name,String uri){ArrayList<String> v=data.get(name);if(v!=null&&v.remove(uri))save();}
    void replace(String name,ArrayList<String> list){if(data.containsKey(name)){data.put(name,new ArrayList<>(new LinkedHashSet<>(list)));save();}}
    void delete(String name){data.remove(name);save();}
    private void save(){JSONArray a=new JSONArray();for(Map.Entry<String,ArrayList<String>> e:data.entrySet()){try{JSONObject o=new JSONObject();o.put("name",e.getKey());o.put("tracks",new JSONArray(e.getValue()));a.put(o);}catch(JSONException ignored){}}prefs.edit().putString("items",a.toString()).apply();}
}
