package com.coldrain.music;

import android.app.Activity;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.net.Uri;
import android.media.AudioManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int BG=0xff050809,PANEL=0xff111c21,TEAL=0xff65c3c5,TEXT=0xffe0e6e8,MUTED=0xff8c9ba0,PICK=10;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<String> names=new ArrayList<>();
    private PlaybackService service;
    private boolean bound,seeking;
    private Intent pendingSelection;
    private int generation=-1;
    private TextView title,status,time;
    private Button play;
    private SeekBar seek;
    private ArrayAdapter<String> adapter;
    private Updater updater;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){service=((PlaybackService.LocalBinder)b).get();generation=-1;refresh();if(pendingSelection!=null){Intent data=pendingSelection;pendingSelection=null;consumeSelection(data);}}
        public void onServiceDisconnected(ComponentName n){service=null;}
    };
    private final Runnable ticker=new Runnable(){public void run(){refresh();handler.postDelayed(this,500);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);setVolumeControlStream(AudioManager.STREAM_MUSIC);
        updater=new Updater(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(20),dp(16)+i.getSystemWindowInsetTop(),dp(20),dp(12)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
        TextView brand=label("COLDRAIN / MUSIC",14,TEAL);brand.setTypeface(null,Typeface.BOLD);root.addView(brand);
        root.addView(label("Моя музыка",30,TEXT));
        LinearLayout toolbar=new LinearLayout(this);
        Button add=button("+ Музыка");add.setOnClickListener(v->pick());toolbar.addView(add,new LinearLayout.LayoutParams(0,-2,1));
        Button updates=button("Обновления");updates.setOnClickListener(v->updater.check(true));toolbar.addView(updates,new LinearLayout.LayoutParams(0,-2,1));root.addView(toolbar);
        ListView list=new ListView(this);adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names){
            @Override public View getView(int p,View v,ViewGroup parent){TextView t=(TextView)super.getView(p,v,parent);t.setTextColor(service!=null&&p==service.selected?TEAL:TEXT);t.setSingleLine(true);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}};
        list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->command(()->service.load(pos)));root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(12),dp(16),dp(12));GradientDrawable bg=new GradientDrawable();bg.setColor(PANEL);bg.setCornerRadius(dp(20));card.setBackground(bg);
        title=label("Ничего не играет",19,TEXT);title.setMaxLines(2);card.addView(title);status=label("Выберите аудиофайл",13,MUTED);card.addView(status);
        seek=new SeekBar(this);seek.setEnabled(false);card.addView(seek);time=label("0:00 / 0:00",12,MUTED);time.setGravity(Gravity.END);card.addView(time);
        LinearLayout controls=new LinearLayout(this);
        Button prev=button("‹");prev.setContentDescription("Предыдущий трек");prev.setOnClickListener(v->command(()->service.step(-1)));
        play=button("▶");play.setContentDescription("Воспроизвести");play.setOnClickListener(v->{if(service!=null&&service.tracks.isEmpty())pick();else command(()->service.toggle());});
        Button next=button("›");next.setContentDescription("Следующий трек");next.setOnClickListener(v->command(()->service.step(1)));
        for(Button b:new Button[]{prev,play,next})controls.addView(b,new LinearLayout.LayoutParams(0,dp(54),1));card.addView(controls);root.addView(card);setContentView(root);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){if(user&&service!=null)time.setText(format(p)+" / "+format(service.duration()));}public void onStartTrackingTouch(SeekBar b){seeking=true;}public void onStopTrackingTouch(SeekBar b){if(service!=null)service.seek(b.getProgress());seeking=false;}});
        updater.check(false);
    }
    private void command(Runnable r){if(service==null)return;try{startService(new Intent(this,PlaybackService.class));r.run();refresh();}catch(RuntimeException e){Toast.makeText(this,"Не удалось запустить воспроизведение",Toast.LENGTH_SHORT).show();}}
    private void refresh(){
        if(service==null)return;
        if(generation!=service.generation){generation=service.generation;names.clear();names.addAll(service.names);adapter.notifyDataSetChanged();}
        title.setText(service.title());status.setText(service.status);boolean p=service.playing();play.setText(p?"Ⅱ":"▶");play.setContentDescription(p?"Пауза":"Воспроизвести");
        int duration=service.duration();seek.setEnabled(duration>0);if(!seeking){seek.setMax(Math.max(1,duration));seek.setProgress(service.position());time.setText(format(service.position())+" / "+format(duration));}
    }
    private void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,PICK);}catch(ActivityNotFoundException e){status.setText("Нет приложения для выбора файлов");}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=PICK||result!=RESULT_OK||data==null)return;
        if(service==null){pendingSelection=data;return;}consumeSelection(data);
    }
    private void consumeSelection(Intent data){
        ClipData clips=data.getClipData();if(clips!=null){for(int i=0;i<clips.getItemCount();i++)add(clips.getItemAt(i).getUri());}else if(data.getData()!=null)add(data.getData());refresh();
        if(service.selected<0&&!service.tracks.isEmpty())command(()->service.load(0));
    }
    private void add(Uri uri){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException e){Toast.makeText(this,"Нет постоянного доступа к файлу",Toast.LENGTH_SHORT).show();return;}String name="Аудиофайл";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}service.add(uri,name);}
    @Override protected void onStart(){super.onStart();bound=bindService(new Intent(this,PlaybackService.class),connection,BIND_AUTO_CREATE);handler.post(ticker);}
    @Override protected void onStop(){handler.removeCallbacks(ticker);if(bound){unbindService(connection);bound=false;}service=null;super.onStop();}
    @Override protected void onDestroy(){updater.close();super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(4),0,dp(4));return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEAL);b.setAllCaps(false);return b;}
    private String format(int ms){int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
}
