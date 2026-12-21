package com.coldrain.music;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.audiofx.Equalizer;
import android.media.audiofx.BassBoost;

final class SoundEngine {
    private final SharedPreferences prefs;
    private Equalizer eq;
    private BassBoost bass;
    private boolean enabled;
    private int attachedId=-1;
    private int strength;
    SoundEngine(Context c){prefs=c.getSharedPreferences("sound",Context.MODE_PRIVATE);enabled=prefs.getBoolean("enabled",false);strength=prefs.getInt("bass",0);}
    boolean enabled(){return enabled;}
    int strength(){return strength;}
    boolean hasEq(){return eq!=null;}
    boolean hasBass(){return bass!=null;}
    void attach(int id){
        if(id>0&&id==attachedId)return;
        detach();
        if(id<=0)return;attachedId=id;
        try{eq=new Equalizer(0,id);for(short b=0;b<eq.getNumberOfBands();b++)eq.setBandLevel(b,clamp(prefs.getInt("band_"+frequency(b),0)));eq.setEnabled(enabled);}catch(RuntimeException e){releaseEq();}
        try{bass=new BassBoost(0,id);if(!bass.getStrengthSupported()){releaseBass();return;}bass.setStrength((short)strength);bass.setEnabled(enabled&&strength>0);}catch(RuntimeException e){releaseBass();}
    }
    void setEnabled(boolean on){enabled=on;prefs.edit().putBoolean("enabled",on).apply();try{if(eq!=null)eq.setEnabled(on);}catch(RuntimeException e){releaseEq();}try{if(bass!=null)bass.setEnabled(on&&strength>0);}catch(RuntimeException e){releaseBass();}}
    int bands(){try{return eq==null?0:eq.getNumberOfBands();}catch(RuntimeException e){releaseEq();return 0;}}
    int min(){try{return eq==null?-1500:eq.getBandLevelRange()[0];}catch(RuntimeException e){return -1500;}}
    int max(){try{return eq==null?1500:eq.getBandLevelRange()[1];}catch(RuntimeException e){return 1500;}}
    private short clamp(int v){return (short)Math.max(min(),Math.min(max(),v));}
    int frequency(int b){try{return eq==null?0:eq.getCenterFreq((short)b);}catch(RuntimeException e){return 0;}}
    int level(int b){try{return eq==null?0:eq.getBandLevel((short)b);}catch(RuntimeException e){return 0;}}
    void band(int b,int value){if(eq==null)return;try{short v=clamp(value);eq.setBandLevel((short)b,v);prefs.edit().putInt("band_"+frequency(b),v).apply();}catch(RuntimeException e){releaseEq();}}
    void bass(int value){strength=Math.max(0,Math.min(1000,value));prefs.edit().putInt("bass",strength).apply();try{if(bass!=null){bass.setStrength((short)strength);bass.setEnabled(enabled&&strength>0);}}catch(RuntimeException e){releaseBass();}}
    int presets(){try{return eq==null?0:eq.getNumberOfPresets();}catch(RuntimeException e){return 0;}}
    String presetName(int i){try{return eq.getPresetName((short)i);}catch(RuntimeException e){return "Preset "+(i+1);}}
    void preset(int i){if(eq==null)return;try{eq.usePreset((short)i);SharedPreferences.Editor edit=prefs.edit();for(int b=0;b<bands();b++)edit.putInt("band_"+frequency(b),level(b));edit.apply();}catch(RuntimeException e){releaseEq();}}
    void reset(){for(int b=0;b<bands();b++)band(b,0);bass(0);}
    private void releaseEq(){if(eq!=null){try{eq.release();}catch(RuntimeException ignored){}eq=null;}}
    private void releaseBass(){if(bass!=null){try{bass.release();}catch(RuntimeException ignored){}bass=null;}}
    void detach(){attachedId=-1;releaseEq();releaseBass();}
}
