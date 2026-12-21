package com.coldrain.music;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.content.ClipData;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.net.Uri;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioFocusRequest;
import android.media.MediaPlayer;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int BG=0xff050809, PANEL=0xff111c21, TEAL=0xff65c3c5, TEXT=0xffe0e6e8, MUTED=0xff8c9ba0;
    private static final int PICK=10;
    private final ArrayList<Uri> tracks=new ArrayList<>();
    private final ArrayList<String> names=new ArrayList<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean ready=false, seeking=false, hasFocus=false, visible=false;
    private int selected=-1;
    private TextView title, status, time;
    private Button play;
    private SeekBar seek;
    private ArrayAdapter<String> adapter;
    private final Runnable ticker=new Runnable(){public void run(){
        if(ready && player!=null && !seeking){int p=player.getCurrentPosition(); seek.setProgress(p); time.setText(format(p)+" / "+format(player.getDuration()));}
        handler.postDelayed(this,500);
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(change->{if(change<0){pause(); if(change==AudioManager.AUDIOFOCUS_LOSS){hasFocus=false;}}},handler).build();
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG); root.setPadding(dp(20),dp(16),dp(20),dp(12));
        root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(dp(20),dp(16)+insets.getSystemWindowInsetTop(),dp(20),dp(12)+insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        TextView brand=label("COLDRAIN / MUSIC",14,TEAL); brand.setTypeface(null,Typeface.BOLD); root.addView(brand);
        root.addView(label("Моя музыка",30,TEXT));
        Button add=button("＋ Добавить музыку"); add.setOnClickListener(v->pick()); root.addView(add);
        ListView list=new ListView(this); list.setDividerHeight(dp(1));
        adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names){@Override public View getView(int position, View view, android.view.ViewGroup parent){TextView t=(TextView)super.getView(position,view,parent);t.setTextColor(position==selected?TEAL:TEXT);t.setTextSize(15);t.setSingleLine(true);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}};
        list.setAdapter(adapter); list.setOnItemClickListener((p,v,pos,id)->load(pos)); root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(16),dp(12),dp(16),dp(12)); card.setBackground(shape(PANEL,20));
        title=label("Ничего не играет",19,TEXT); title.setMaxLines(2); card.addView(title);
        status=label("Выберите аудиофайл",13,MUTED); card.addView(status);
        seek=new SeekBar(this); seek.setEnabled(false); card.addView(seek);
        time=label("0:00 / 0:00",12,MUTED); time.setGravity(Gravity.END); card.addView(time);
        LinearLayout controls=new LinearLayout(this); controls.setGravity(Gravity.CENTER);
        Button prev=button("‹"); prev.setContentDescription("Предыдущий трек"); prev.setOnClickListener(v->step(-1));
        play=button("▶"); play.setContentDescription("Воспроизвести"); play.setOnClickListener(v->toggle());
        Button next=button("›"); next.setContentDescription("Следующий трек"); next.setOnClickListener(v->step(1));
        for(Button b:new Button[]{prev,play,next})controls.addView(b,new LinearLayout.LayoutParams(0,dp(54),1));
        card.addView(controls); root.addView(card); setContentView(root);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int progress,boolean user){if(user&&ready)time.setText(format(progress)+" / "+format(player.getDuration()));}public void onStartTrackingTouch(SeekBar b){seeking=true;}public void onStopTrackingTouch(SeekBar b){if(ready&&player!=null)player.seekTo(b.getProgress());seeking=false;}});
    }
    private void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,PICK);}catch(android.content.ActivityNotFoundException e){status.setText("Нет приложения для выбора файлов");}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=PICK||result!=RESULT_OK||data==null)return;ClipData clips=data.getClipData();if(clips!=null){for(int i=0;i<clips.getItemCount();i++)add(clips.getItemAt(i).getUri());}else if(data.getData()!=null)add(data.getData());adapter.notifyDataSetChanged();if(selected<0&&!tracks.isEmpty())load(0);}
    private void add(Uri uri){if(tracks.contains(uri))return;String name="Аудиофайл";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}tracks.add(uri);names.add(name);}
    private void load(int index){if(index<0||index>=tracks.size())return;release();selected=index;adapter.notifyDataSetChanged();title.setText(names.get(index));status.setText("Загрузка…");MediaPlayer p=new MediaPlayer();player=p;
        try{p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());p.setDataSource(this,tracks.get(index));
            p.setOnPreparedListener(m->{if(m!=player)return;ready=true;seek.setEnabled(true);seek.setMax(m.getDuration());status.setText("Готово");if(visible)start();});
            p.setOnCompletionListener(m->{if(m!=player)return;if(selected+1<tracks.size())load(selected+1);else{pause();m.seekTo(0);status.setText("Очередь завершена");}});
            p.setOnErrorListener((m,what,extra)->{if(m==player)error();return true;});p.prepareAsync();
        }catch(Exception e){error();}
    }
    private void start(){if(!visible||!ready||player==null)return;if(!hasFocus){hasFocus=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}if(!hasFocus){status.setText("Звук занят другим приложением");return;}player.start();play.setText("Ⅱ");play.setContentDescription("Пауза");status.setText("Воспроизведение");}
    private void pause(){if(ready&&player!=null&&player.isPlaying())player.pause();if(play!=null){play.setText("▶");play.setContentDescription("Воспроизвести");}if(ready)status.setText("Пауза");}
    private void toggle(){if(ready&&player!=null){if(player.isPlaying())pause();else start();}else if(player==null&&!tracks.isEmpty())load(Math.max(0,selected));else if(tracks.isEmpty())pick();}
    private void step(int direction){if(!tracks.isEmpty())load((Math.max(0,selected)+direction+tracks.size())%tracks.size());}
    private void error(){release();status.setText("Не удалось открыть аудио");}
    private void release(){ready=false;seeking=false;if(player!=null){player.release();player=null;}if(hasFocus){audio.abandonAudioFocusRequest(focus);hasFocus=false;}if(seek!=null){seek.setProgress(0);seek.setEnabled(false);time.setText("0:00 / 0:00");play.setText("▶");play.setContentDescription("Воспроизвести");}}
    @Override protected void onStart(){super.onStart();visible=true;handler.post(ticker);}
    @Override protected void onStop(){visible=false;handler.removeCallbacks(ticker);pause();if(hasFocus){audio.abandonAudioFocusRequest(focus);hasFocus=false;}super.onStop();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);release();super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(4),0,dp(4));return v;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEAL);b.setAllCaps(false);return b;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private String format(int ms){int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
}
