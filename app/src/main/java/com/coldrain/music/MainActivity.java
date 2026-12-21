package com.coldrain.music;

import android.app.Activity;
import android.Manifest;
import android.content.pm.PackageManager;
import android.text.*;
import android.graphics.Bitmap;
import java.util.*;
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
    private final ArrayList<Integer> visibleTracks=new ArrayList<>();
    private final ArrayList<String> displayRows=new ArrayList<>();
    private Library library;
    private ArrayList<Library.Track> scanPending;
    private boolean scanned,scanning;
    private String filter="";
    private int grouping;
    private TextView count;
    private ImageView nowCover;
    private Uri coverUri;
    private String lastTitle="",lastStatus="";
    private boolean lastPlaying;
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
        public void onServiceConnected(ComponentName n,IBinder b){service=((PlaybackService.LocalBinder)b).get();generation=-1;if(scanPending!=null){service.mergeLibrary(scanPending);scanPending=null;}refresh();if(pendingSelection!=null){Intent data=pendingSelection;pendingSelection=null;consumeSelection(data);}}
        public void onServiceDisconnected(ComponentName n){service=null;}
    };
    private final Runnable ticker=new Runnable(){public void run(){refresh();handler.postDelayed(this,500);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);setVolumeControlStream(AudioManager.STREAM_MUSIC);
        updater=new Updater(this);library=new Library(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(20),dp(16)+i.getSystemWindowInsetTop(),dp(20),dp(12)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
        TextView brand=label("COLDRAIN / MUSIC",14,TEAL);brand.setTypeface(null,Typeface.BOLD);root.addView(brand);
        root.addView(label("Медиатека",30,TEXT));
        LinearLayout toolbar=new LinearLayout(this);
        Button add=button("+ Музыка");add.setOnClickListener(v->pick());toolbar.addView(add,new LinearLayout.LayoutParams(0,-2,1));
        Button updates=button("Обновления");updates.setOnClickListener(v->updater.check(true));toolbar.addView(updates,new LinearLayout.LayoutParams(0,-2,1));root.addView(toolbar);
        Button scan=button("Обновить медиатеку");scan.setOnClickListener(v->requestScan(true));root.addView(scan);
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setHint("Поиск треков, альбомов, исполнителей");root.addView(search);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int n,int after){}public void onTextChanged(CharSequence s,int start,int before,int n){filter=s.toString().trim().toLowerCase(Locale.ROOT);rebuild();}public void afterTextChanged(Editable e){}});
        LinearLayout tabs=new LinearLayout(this);String[] sections={"Треки","Альбомы","Исполнители"};for(int i=0;i<sections.length;i++){final int mode=i;Button b=button(sections[i]);b.setOnClickListener(v->{grouping=mode;rebuild();});tabs.addView(b,new LinearLayout.LayoutParams(0,-2,1));}root.addView(tabs);
        count=label("Музыка на устройстве",12,MUTED);root.addView(count);
        ListView list=new ListView(this);list.setDividerHeight(dp(1));
        adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,displayRows){
            @Override public View getView(int p,View v,ViewGroup parent){
                LinearLayout row;if(v instanceof LinearLayout)row=(LinearLayout)v;else{row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(4),dp(6),dp(4),dp(6));ImageView image=new ImageView(MainActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);row.addView(image,new LinearLayout.LayoutParams(dp(44),dp(44)));TextView text=label("",15,TEXT);text.setMaxLines(2);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setPadding(dp(12),0,0,0);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));}
                ImageView image=(ImageView)row.getChildAt(0);TextView text=(TextView)row.getChildAt(1);
                int index=visibleTracks.get(p);text.setText(displayRows.get(p));text.setTextColor(index<0?TEAL:service!=null&&index==service.selected?TEAL:TEXT);
                image.setImageResource(android.R.drawable.ic_media_play);image.setTag(null);image.setVisibility(index<0?View.GONE:View.VISIBLE);
                if(index>=0&&service!=null&&index<service.tracks.size()){Uri uri=service.tracks.get(index);image.setTag(uri);library.cover(uri,(key,b)->{if(key.equals(image.getTag()))image.setImageBitmap(b);});}
                return row;
            }};
        list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->{int index=visibleTracks.get(pos);if(index>=0)command(()->service.load(index));});root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(12),dp(16),dp(12));GradientDrawable bg=new GradientDrawable();bg.setColor(PANEL);bg.setCornerRadius(dp(20));card.setBackground(bg);
        LinearLayout now=new LinearLayout(this);now.setGravity(Gravity.CENTER_VERTICAL);nowCover=new ImageView(this);nowCover.setScaleType(ImageView.ScaleType.CENTER_CROP);nowCover.setImageResource(android.R.drawable.ic_media_play);now.addView(nowCover,new LinearLayout.LayoutParams(dp(48),dp(48)));title=label("Ничего не играет",19,TEXT);title.setMaxLines(2);title.setPadding(dp(12),0,0,0);now.addView(title,new LinearLayout.LayoutParams(0,-2,1));card.addView(now);status=label("Выберите аудиофайл",13,MUTED);card.addView(status);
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
        if(generation!=service.generation){generation=service.generation;rebuild();}
        String t=service.title();if(!t.equals(lastTitle)){lastTitle=t;title.setText(t);}
        if(!service.status.equals(lastStatus)){lastStatus=service.status;status.setText(lastStatus);}
        boolean p=service.playing();if(p!=lastPlaying){lastPlaying=p;play.setText(p?"Ⅱ":"▶");play.setContentDescription(p?"Пауза":"Воспроизвести");}
        Uri uri=service.selected>=0&&service.selected<service.tracks.size()?service.tracks.get(service.selected):null;
        if(!java.util.Objects.equals(uri,coverUri)){coverUri=uri;nowCover.setImageResource(android.R.drawable.ic_media_play);if(uri!=null)library.cover(uri,(key,b)->{if(key.equals(coverUri))nowCover.setImageBitmap(b);});}
        int duration=service.duration();seek.setEnabled(duration>0);if(!seeking){seek.setMax(Math.max(1,duration));seek.setProgress(service.position());time.setText(format(service.position())+" / "+format(duration));}
    }
    private void rebuild(){
        if(adapter==null||service==null)return;
        visibleTracks.clear();displayRows.clear();
        java.util.TreeMap<String,ArrayList<Integer>> groups=new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        int matched=0;
        for(int i=0;i<service.metadata.size();i++){Library.Track t=service.metadata.get(i);if(!(t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(filter))continue;matched++;String key=grouping==1?t.album:grouping==2?t.artist:"";groups.computeIfAbsent(key,k->new ArrayList<>()).add(i);}
        for(java.util.Map.Entry<String,ArrayList<Integer>> e:groups.entrySet()){if(grouping!=0){visibleTracks.add(-1);displayRows.add(e.getKey()+" · "+e.getValue().size());}for(int i:e.getValue()){Library.Track t=service.metadata.get(i);visibleTracks.add(i);displayRows.add(t.title+"\n"+t.artist+" · "+t.album);}}
        count.setText("Треков: "+matched+" / "+service.tracks.size());adapter.notifyDataSetChanged();
    }
    private String readPermission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
    private void requestScan(boolean ask){
        if(checkSelfPermission(readPermission())!=PackageManager.PERMISSION_GRANTED){if(ask)requestPermissions(new String[]{readPermission()},40);else count.setText("Разрешите доступ через «Обновить медиатеку»");return;}
        if(scanning)return;scanning=true;count.setText("Поиск музыки…");
        library.scan((rows,error)->{scanning=false;if(error!=null){count.setText(error);return;}scanned=true;if(service!=null){service.mergeLibrary(rows);refresh();}else scanPending=rows;});
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==40&&results.length>0){if(results[0]==PackageManager.PERMISSION_GRANTED)requestScan(false);else count.setText("Доступ отклонён — можно выбрать файлы вручную");}}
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
    @Override protected void onStart(){super.onStart();bound=bindService(new Intent(this,PlaybackService.class),connection,BIND_AUTO_CREATE);handler.post(ticker);if(!scanned)requestScan(false);}
    @Override protected void onStop(){handler.removeCallbacks(ticker);if(bound){unbindService(connection);bound=false;}service=null;super.onStop();}
    @Override protected void onDestroy(){updater.close();library.close();super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(4),0,dp(4));return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEAL);b.setAllCaps(false);return b;}
    private String format(int ms){int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
}
