package com.coldrain.music;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.util.ArrayList;

public final class PlaybackService extends Service {
    final ArrayList<Uri> tracks=new ArrayList<>();
    final ArrayList<String> names=new ArrayList<>();
    private final ArrayList<Uri> playbackQueue=new ArrayList<>();
    private final java.util.HashMap<Uri,Integer> trackIndices=new java.util.HashMap<>();
    private int audioSessionId=AudioManager.ERROR;
    private final ArrayList<Uri> shuffledQueue=new ArrayList<>();
    SoundEngine sound;
    boolean shuffle=false;
    int repeat=0;
    final ArrayList<Library.Track> metadata=new ArrayList<>();
    private final java.util.HashSet<Uri> manual=new java.util.HashSet<>();
    int selected=-1, generation=0;
    private Runnable uiListener;
    void setUiListener(Runnable listener){uiListener=listener;}
    private void signalUi(){if(uiListener!=null)uiListener.run();}
    String status="Выберите аудиофайл";
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean ready, focused, foreground, autoPlay;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final IBinder binder=new LocalBinder();
    private final Runnable expire=()->{if(!playing()&&!autoPlay){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;stopSelf();}};
    public final class LocalBinder extends Binder { PlaybackService get(){return PlaybackService.this;} }
    private final BroadcastReceiver noisy=new BroadcastReceiver(){public void onReceive(Context c,Intent i){pause();}};
    @Override public void onCreate(){
        super.onCreate();
        sound=new SoundEngine(this);
        SharedPreferences options=getSharedPreferences("playback",MODE_PRIVATE);shuffle=options.getBoolean("shuffle",false);repeat=Math.max(0,Math.min(2,options.getInt("repeat",0)));
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        audioSessionId=audio.generateAudioSessionId();
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes())
            .setOnAudioFocusChangeListener(change->{if(change<0)pause();},handler).build();
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("playback","Воспроизведение",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"ColdrainMusic");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){resume();}
            @Override public void onPause(){pause();}
            @Override public void onSkipToNext(){step(1);}
            @Override public void onSkipToPrevious(){step(-1);}
            @Override public void onSeekTo(long pos){seek((int)Math.min(Integer.MAX_VALUE,Math.max(0,pos)));}
            @Override public void onStop(){pause();stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;stopSelf();}
        },handler);
        session.setSessionActivity(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);
        restore();
    }
    private AudioAttributes attributes(){return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();}
    @Override public IBinder onBind(Intent i){return binder;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        String action=i==null?null:i.getAction();
        if("next".equals(action))step(1);else if("prev".equals(action))step(-1);else if("toggle".equals(action))toggle();else if("pause".equals(action))pause();
        else if(autoPlay||playing())promote();else stopSelf();
        return START_NOT_STICKY;
    }
    void add(Uri uri,String name){
        if(manual.add(uri)){if(!trackIndices.containsKey(uri)){trackIndices.put(uri,tracks.size());tracks.add(uri);names.add(name);metadata.add(new Library.Track(uri,name,null,null,0));if(shuffle&&playbackQueue.isEmpty())shuffledQueue.add(uri);}generation++;save();signalUi();}
    }
    private void save(){JSONArray a=new JSONArray();for(int i=0;i<tracks.size();i++){if(!manual.contains(tracks.get(i)))continue;JSONObject o=new JSONObject();try{o.put("uri",tracks.get(i).toString());o.put("name",names.get(i));a.put(o);}catch(JSONException ignored){}}getSharedPreferences("library",MODE_PRIVATE).edit().putString("tracks",a.toString()).apply();}
    private void restore(){try{JSONArray a=new JSONArray(getSharedPreferences("library",MODE_PRIVATE).getString("tracks","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);Uri uri=Uri.parse(o.getString("uri"));String name=o.getString("name");manual.add(uri);trackIndices.put(uri,tracks.size());tracks.add(uri);names.add(name);metadata.add(new Library.Track(uri,name,null,null,0));}}catch(JSONException ignored){}generation++;}
    void mergeLibrary(ArrayList<Library.Track> rows){
        Uri current=selected>=0&&selected<tracks.size()?tracks.get(selected):null;
        Library.Track active=selected>=0&&selected<metadata.size()?metadata.get(selected):null;
        java.util.LinkedHashMap<Uri,Library.Track> next=new java.util.LinkedHashMap<>();
        for(Library.Track t:rows)next.put(t.uri,t);
        for(Library.Track t:metadata)if(manual.contains(t.uri)||t.uri.equals(current))next.putIfAbsent(t.uri,t);
        if(current!=null&&active!=null)next.putIfAbsent(current,active);
        tracks.clear();names.clear();metadata.clear();trackIndices.clear();selected=-1;
        for(Library.Track t:next.values()){if(t.uri.equals(current))selected=tracks.size();trackIndices.put(t.uri,tracks.size());tracks.add(t.uri);names.add(t.title);metadata.add(t);}
        if(shuffle){java.util.List<Uri> source=playbackQueue.isEmpty()?tracks:playbackQueue;java.util.HashSet<Uri> allowed=new java.util.HashSet<>(source);shuffledQueue.removeIf(u->!allowed.contains(u)||!trackIndices.containsKey(u));java.util.HashSet<Uri> present=new java.util.HashSet<>(shuffledQueue);for(Uri u:source)if(trackIndices.containsKey(u)&&present.add(u))shuffledQueue.add(u);}
        generation++;signalUi();
    }
    void playQueue(java.util.List<Uri> queue,Uri chosen){playbackQueue.clear();playbackQueue.addAll(queue);if(shuffle)rebuildShuffle(chosen);else shuffledQueue.clear();int index=indexOf(chosen);if(index>=0)load(index);}
    ArrayList<Uri> queueSnapshot(){
        java.util.List<Uri> source=shuffle&&!shuffledQueue.isEmpty()?shuffledQueue:playbackQueue.isEmpty()?tracks:playbackQueue;
        ArrayList<Uri> result=new ArrayList<>();for(Uri u:source)if(indexOf(u)>=0)result.add(u);return result;
    }
    private long sleepDeadline=0;
    private final Runnable sleepStop=()->{sleepDeadline=0;pause();};
    long sleepRemaining(){return Math.max(0,sleepDeadline-SystemClock.elapsedRealtime());}
    void setSleepTimer(int minutes){handler.removeCallbacks(sleepStop);sleepDeadline=minutes>0?SystemClock.elapsedRealtime()+minutes*60000L:0;if(minutes>0)handler.postDelayed(sleepStop,minutes*60000L);}
    int indexOf(Uri uri){Integer i=trackIndices.get(uri);return i==null?-1:i;}
    private void rebuildShuffle(Uri first){shuffledQueue.clear();shuffledQueue.addAll(playbackQueue.isEmpty()?tracks:playbackQueue);java.util.Collections.shuffle(shuffledQueue);if(first!=null&&shuffledQueue.remove(first))shuffledQueue.add(0,first);}
    void toggleShuffle(){shuffle=!shuffle;if(shuffle)rebuildShuffle(selected>=0&&selected<tracks.size()?tracks.get(selected):null);saveModes();}
    void cycleRepeat(){repeat=(repeat+1)%3;saveModes();}
    private void saveModes(){getSharedPreferences("playback",MODE_PRIVATE).edit().putBoolean("shuffle",shuffle).putInt("repeat",repeat).apply();}
    private int adjacent(int direction,boolean wrap){
        if(shuffle&&shuffledQueue.isEmpty())rebuildShuffle(selected>=0&&selected<tracks.size()?tracks.get(selected):null);
        java.util.List<Uri> queue=shuffle?shuffledQueue:playbackQueue.isEmpty()?tracks:playbackQueue;if(queue.isEmpty())return -1;
        Uri current=selected>=0&&selected<tracks.size()?tracks.get(selected):null;int pos=queue.indexOf(current);if(pos<0)pos=direction>0?-1:queue.size();
        for(int offset=1;offset<=queue.size();offset++){int next=pos+direction*offset;if(!wrap&&(next<0||next>=queue.size()))return -1;int index=indexOf(queue.get(Math.floorMod(next,queue.size())));if(index>=0)return index;}return -1;
    }
    void load(int index){
        if(index<0||index>=tracks.size())return;
        releaseForTransition();selected=index;autoPlay=true;status="Загрузка…";handler.removeCallbacks(expire);
        try{
            promote();publish();
            MediaPlayer p=new MediaPlayer();player=p;if(audioSessionId>0){try{p.setAudioSessionId(audioSessionId);}catch(RuntimeException ignored){audioSessionId=AudioManager.ERROR;}}p.setAudioAttributes(attributes());p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);p.setDataSource(this,tracks.get(index));
            p.setOnPreparedListener(m->{if(m!=player)return;ready=true;sound.attach(m.getAudioSessionId());if(autoPlay)resume();else publish();});
            p.setOnCompletionListener(m->{if(m!=player)return;if(repeat==2){m.seekTo(0);resume();return;}int next=adjacent(1,repeat==1);if(next>=0)load(next);else{pause();m.seekTo(0);status="Очередь завершена";publish();}});
            p.setOnErrorListener((m,w,e)->{if(m==player)fail();return true;});p.prepareAsync();
        }catch(Exception e){fail();}
    }
    void resume(){
        if(player==null){if(!tracks.isEmpty())load(Math.max(0,selected));return;}
        autoPlay=true;if(!ready){publish();return;}
        try{promote();if(!focused)focused=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if(!focused){pause();status="Звук занят другим приложением";publish();return;}
            player.start();status="Воспроизведение";handler.removeCallbacks(expire);publish();
        }catch(RuntimeException e){fail();}
    }
    void pause(){
        autoPlay=false;if(playing())player.pause();abandon();status=ready?"Пауза":"Остановлено";publish();
        handler.removeCallbacks(expire);handler.postDelayed(expire,60000);
    }
    void toggle(){if(playing()||autoPlay)pause();else resume();}
    void step(int d){int next=adjacent(d,true);if(next>=0)load(next);}
    void seek(int p){if(ready&&player!=null){player.seekTo(Math.max(0,Math.min(p,duration())));publish();}}
    boolean playing(){return ready&&player!=null&&player.isPlaying();}
    int position(){return ready&&player!=null?player.getCurrentPosition():0;}
    int duration(){return ready&&player!=null?player.getDuration():0;}
    String title(){return selected>=0&&selected<names.size()?names.get(selected):"Ничего не играет";}
    private void abandon(){if(focused){audio.abandonAudioFocusRequest(focus);focused=false;}}
    private void releaseForTransition(){ready=false;autoPlay=false;if(player!=null){player.release();player=null;}}
    private void releasePlayer(){abandon();if(sound!=null)sound.detach();releaseForTransition();}
    private void fail(){releasePlayer();status="Не удалось открыть аудио";publish();handler.removeCallbacks(expire);handler.postDelayed(expire,1000);}
    private PendingIntent command(String action,int id){return PendingIntent.getService(this,id,new Intent(this,PlaybackService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private Notification notification(){
        return new Notification.Builder(this,"playback").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title()).setContentText(status)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(playing())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Назад",command("prev",1)).build())
            .addAction(new Notification.Action.Builder(playing()?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing()?"Пауза":"Играть",command("toggle",2)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Далее",command("next",3)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
    }
    private void promote(){
        session.setActive(selected>=0);
        if(!foreground){startForeground(10,notification());foreground=true;}
    }
    // Only MediaStyle notifications with an active MediaSession are sent here.
    @android.annotation.SuppressLint("NotificationPermission")
    private void publish(){
        if(session==null)return;
        int state=playing()?PlaybackState.STATE_PLAYING:autoPlay&&!ready?PlaybackState.STATE_BUFFERING:ready?PlaybackState.STATE_PAUSED:PlaybackState.STATE_STOPPED;
        session.setActive(selected>=0);
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title()).putString(MediaMetadata.METADATA_KEY_ARTIST,selected>=0&&selected<metadata.size()?metadata.get(selected).artist:"").putString(MediaMetadata.METADATA_KEY_ALBUM,selected>=0&&selected<metadata.size()?metadata.get(selected).album:"").putLong(MediaMetadata.METADATA_KEY_DURATION,duration()).build());
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP).setState(state,position(),playing()?1f:0f).build());
        if(foreground)getSystemService(NotificationManager.class).notify(10,notification());
        signalUi();
    }
    @Override public void onDestroy(){uiListener=null;handler.removeCallbacksAndMessages(null);releasePlayer();unregisterReceiver(noisy);session.release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
