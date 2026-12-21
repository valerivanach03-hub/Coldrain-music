package com.coldrain.music;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=0xff050809, PANEL=0xff111c21, SURFACE=0xff0c1418, LINE=0xff233238, TEAL=0xff65c3c5, TEXT=0xffe0e6e8, MUTED=0xff91a2a8, PICK=10;
    private static final int LIBRARY=0, SEARCH=1, SETTINGS=2, PLAYER=3;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<Row> rows=new ArrayList<>();
    private Library library;
    private PlaybackService service;
    private Updater updater;
    private boolean bound,scanned,scanning,seeking,started;
    private Intent pendingSelection;
    private ArrayList<Library.Track> scanPending;
    private int generation=-1, page=LIBRARY, previousPage=LIBRARY, grouping=0;
    private String group=null, filter="", scanError="";
    private LinearLayout root,header,libraryPage,empty,mini,nav,playerPage,settingsPage,tabs,searchBox;
    private FrameLayout body,listArea;
    private TextView heading,subtitle,count,emptyTitle,emptyText,miniTitle,miniArtist,fullTitle,fullArtist,elapsed,total;
    private TextView emptyAction;
    private EditText search;
    private ListView list;
    private TrackAdapter adapter;
    private ImageView miniCover,fullCover;
    private ImageButton miniPlay,fullPlay;
    private ProgressBar miniProgress;
    private SeekBar fullSeek;
    private ImageButton shuffleButton,repeatButton,favoriteButton;
    private Uri favoriteUri;private boolean favoriteState;
    private int modeStamp=-1;
    private final TextView[] tabLabels=new TextView[2];
    private PlaylistStore playlists;
    private ImageButton headerMenu,headerSearch;
    private final LinearLayout[] navItems=new LinearLayout[3];
    private final ImageView[] navIcons=new ImageView[3];
    private final TextView[] navLabels=new TextView[3];
    private Uri coverUri,largeCoverUri;
    private final Runnable uiRefresh=()->{if(started){refresh();scheduleTicker();}};
    private void signalUi(){handler.removeCallbacks(uiRefresh);handler.post(uiRefresh);}
    private void scheduleTicker(){handler.removeCallbacks(ticker);if(started&&service!=null&&service.playing())handler.postDelayed(ticker,page==PLAYER?500:1000);}
    private int lastSelected=-2;
    private boolean lastPlaying;
    private String lastTitle="",lastArtist="",lastStatus="";
    private final Runnable ticker=new Runnable(){public void run(){if(started){refresh();scheduleTicker();}}};
    private final Runnable searchDebounce=()->rebuild();
    private final Runnable delayedUpdate=()->{if(started)updater.check(false);};
    private final Runnable thisActivityListener=()->signalUi();
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder){
            service=((PlaybackService.LocalBinder)binder).get();service.setUiListener(thisActivityListener);generation=-1;lastSelected=-2;modeStamp=-1;
            if(scanPending!=null){service.mergeLibrary(scanPending);scanPending=null;}
            refresh();scheduleTicker();
            if(pendingSelection!=null){Intent i=pendingSelection;pendingSelection=null;consumeSelection(i);}
            if(!scanned||service.metadata.isEmpty())requestScan(false);
        }
        public void onServiceDisconnected(ComponentName name){service=null;handler.removeCallbacks(ticker);}
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        library=new Library(this);updater=new Updater(this);playlists=new PlaylistStore(this);
        root=vertical();root.setBackground(new Atmosphere(false));root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int bottom=Math.max(insets.getSystemWindowInsetBottom(),0);
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),bottom);
            return insets.consumeSystemWindowInsets();
        });
        buildHeader();
        body=new FrameLayout(this);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        buildLibrary();buildSettings();buildPlayer();buildMini();buildNav();
        setContentView(root);root.requestFocus();showPage(LIBRARY);
    }
    private void buildHeader(){
        header=horizontal();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(8),dp(2),dp(8),dp(2));
        headerMenu=iconButton("menu","Настройки",TEXT,Color.TRANSPARENT,48);
        headerMenu.setOnClickListener(v->showPage(page==SETTINGS?LIBRARY:SETTINGS));header.addView(headerMenu);
        heading=text("COLDRAIN MUSIC",16,TEXT,true);heading.setGravity(Gravity.CENTER);heading.setLetterSpacing(.06f);heading.setSingleLine(true);header.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1));
        headerSearch=iconButton("search","Поиск",TEXT,Color.TRANSPARENT,48);headerSearch.setOnClickListener(v->showPage(page==SEARCH?LIBRARY:SEARCH));header.addView(headerSearch);root.addView(header);
    }
    private void buildLibrary(){
        libraryPage=vertical();libraryPage.setPadding(dp(16),0,dp(16),0);body.addView(libraryPage,new FrameLayout.LayoutParams(-1,-1));
        searchBox=horizontal();searchBox.setGravity(Gravity.CENTER_VERTICAL);searchBox.setBackground(round(PANEL,14));searchBox.setPadding(dp(12),0,dp(8),0);
        ImageView mag=iconImage("search",MUTED,24);searchBox.addView(mag,new LinearLayout.LayoutParams(dp(24),dp(24)));
        search=new EditText(this);search.setSingleLine(true);search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setTextSize(15);search.setHint("Трек, альбом, исполнитель");search.setBackground(null);search.setPadding(dp(12),0,dp(4),0);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBox.addView(search,new LinearLayout.LayoutParams(0,dp(52),1));
        ImageButton clear=iconButton("close","Очистить поиск",MUTED,PANEL,48);clear.setOnClickListener(v->search.setText(""));searchBox.addView(clear);
        libraryPage.addView(searchBox);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){filter=s.toString().trim().toLowerCase(Locale.ROOT);handler.removeCallbacks(searchDebounce);handler.postDelayed(searchDebounce,120);}public void afterTextChanged(Editable e){}});
        search.setOnEditorActionListener((v,id,event)->{hideKeyboard();return true;});
        tabs=horizontal();tabs.setBackground(outlined(PANEL,24));tabs.setPadding(dp(3),dp(3),dp(3),dp(3));String[] labels={"Треки","Плейлисты"};
        for(int i=0;i<2;i++){final int mode=i;TextView t=text(labels[i],14,TEXT,true);t.setGravity(Gravity.CENTER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(38),1);if(i>0)lp.leftMargin=dp(2);tabs.addView(t,lp);tabLabels[i]=t;t.setOnClickListener(v->{grouping=mode;group=null;rebuild();updateTabs();});}
        libraryPage.addView(tabs);count=text("",12,MUTED,false);count.setPadding(dp(4),dp(4),0,dp(4));libraryPage.addView(count);
        listArea=new FrameLayout(this);libraryPage.addView(listArea,new LinearLayout.LayoutParams(-1,0,1));
        list=new ListView(this);list.setDivider(null);list.setSelector(new android.graphics.drawable.ColorDrawable(0x1565c3c5));list.setClipToPadding(false);list.setPadding(0,0,0,dp(8));adapter=new TrackAdapter();list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,pos,id)->{if(pos>=rows.size())return;Row r=rows.get(pos);if(r.index==-3){createPlaylist(null);}else if(r.index==-2){group=null;rebuild();}else if(r.index==-1){group=r.title;rebuild();list.setSelection(0);}else playRow(r);});
        list.setOnItemLongClickListener((p,v,pos,id)->{if(pos<rows.size())rowMenu(v,rows.get(pos));return true;});
        listArea.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=vertical();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(16),dp(12),dp(16),dp(12));
        ImageView art=iconImage("music",TEAL,42);art.setBackground(round(PANEL,26));art.setPadding(dp(18),dp(18),dp(18),dp(18));empty.addView(art,new LinearLayout.LayoutParams(dp(84),dp(84)));
        emptyTitle=text("Здесь будет ваша музыка",21,TEXT,true);emptyTitle.setGravity(Gravity.CENTER);LinearLayout.LayoutParams et=new LinearLayout.LayoutParams(-1,-2);et.topMargin=dp(18);empty.addView(emptyTitle,et);
        emptyText=text("Добавьте файлы или разрешите доступ к музыке на устройстве.",14,MUTED,false);emptyText.setGravity(Gravity.CENTER);emptyText.setPadding(0,dp(10),0,dp(16));empty.addView(emptyText);
        emptyAction=action("Найти музыку",true);emptyAction.setOnClickListener(v->requestScan(true));empty.addView(emptyAction,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView manual=action("Выбрать файлы вручную",false);manual.setOnClickListener(v->pick());LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,dp(48));mp.topMargin=dp(8);empty.addView(manual,mp);
        listArea.addView(empty,new FrameLayout.LayoutParams(-1,-1));updateTabs();
    }
    private void buildSettings(){
        settingsPage=vertical();settingsPage.setPadding(dp(16),dp(10),dp(16),dp(12));body.addView(settingsPage,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);settingsPage.addView(scroll,new LinearLayout.LayoutParams(-1,-1));LinearLayout content=vertical();scroll.addView(content);
        section(content,"МУЗЫКА");
        setting(content,"music","Добавить файлы","Выбор отдельных аудиофайлов",()->pick());
        setting(content,"refresh","Обновить медиатеку","Найти музыку на устройстве",()->requestScan(true));
        section(content,"ЗВУК");
        setting(content,"equalizer","Эквалайзер","Частоты, пресеты и усиление баса",()->showSound());
        section(content,"ПРИЛОЖЕНИЕ");
        setting(content,"download","Проверить обновления","Новые версии Coldrain Music",()->updater.check(true));
        setting(content,"info","О приложении","Coldrain Music · 0.9.2",()->new android.app.AlertDialog.Builder(this).setTitle("Coldrain Music").setMessage("Версия 0.9.2\nНативный музыкальный плеер.\nЛокальное воспроизведение без рекламы.").setPositiveButton("OK",null).show());
    }
    private void section(LinearLayout parent,String s){TextView v=text(s,11,TEAL,true);v.setLetterSpacing(.12f);v.setPadding(dp(4),dp(18),0,dp(10));parent.addView(v);}
    private void setting(LinearLayout parent,String symbol,String name,String detail,Runnable run){
        LinearLayout r=horizontal();r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(14),dp(12),dp(12),dp(12));r.setBackground(ripple(PANEL,16));r.setMinimumHeight(dp(72));
        r.addView(iconImage(symbol,TEAL,24),new LinearLayout.LayoutParams(dp(26),dp(26)));
        LinearLayout t=vertical();t.setPadding(dp(12),0,dp(8),0);t.addView(text(name,16,TEXT,true));t.addView(text(detail,12,MUTED,false));r.addView(t,new LinearLayout.LayoutParams(0,-2,1));r.addView(iconImage("chevron",MUTED,18),new LinearLayout.LayoutParams(dp(18),dp(18)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);parent.addView(r,lp);r.setOnClickListener(v->run.run());r.setFocusable(true);
    }
    private void buildMini(){
        mini=vertical();mini.setBackground(softCard(18));mini.setPadding(dp(8),dp(2),dp(4),dp(2));
        LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);
        miniCover=coverView();row.addView(miniCover,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout info=vertical();info.setPadding(dp(10),0,0,0);miniTitle=text("Ничего не играет",15,TEXT,true);ellipsize(miniTitle);miniArtist=text("Выберите композицию",12,MUTED,false);ellipsize(miniArtist);info.addView(miniTitle);info.addView(miniArtist);row.addView(info,new LinearLayout.LayoutParams(0,dp(48),1));info.setGravity(Gravity.CENTER_VERTICAL);info.setOnClickListener(v->showPage(PLAYER));miniCover.setOnClickListener(v->showPage(PLAYER));
        miniPlay=iconButton("play","Воспроизвести",TEAL,SURFACE,48);miniPlay.setOnClickListener(v->toggle());row.addView(miniPlay);ImageButton next=iconButton("next","Следующий трек",TEXT,PANEL,48);next.setOnClickListener(v->command(()->service.step(1)));row.addView(next);mini.addView(row);
        miniProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);miniProgress.setMax(1000);miniProgress.setProgressTintList(ColorStateList.valueOf(TEAL));miniProgress.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));mini.addView(miniProgress,new LinearLayout.LayoutParams(-1,dp(4)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(12),dp(2),dp(12),dp(2));root.addView(mini,lp);
    }
    private void buildNav(){
        nav=horizontal();nav.setPadding(dp(12),dp(2),dp(12),dp(4));LinearLayout item=vertical();item.setGravity(Gravity.CENTER);item.setBackground(ripple(PANEL,16));
        item.addView(iconImage("music",TEAL,20),new LinearLayout.LayoutParams(dp(20),dp(20)));TextView label=text("Музыка",11,TEAL,true);label.setGravity(Gravity.CENTER);item.addView(label);
        item.setContentDescription("Музыка");item.setFocusable(true);item.setOnClickListener(v->showPage(LIBRARY));nav.addView(item,new LinearLayout.LayoutParams(-1,dp(46)));root.addView(nav);
    }
    private void buildPlayer(){
        playerPage=vertical();playerPage.setBackground(new Atmosphere(true));body.addView(playerPage,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);playerPage.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout content=vertical();content.setPadding(dp(20),dp(2),dp(20),dp(20));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        LinearLayout top=horizontal();top.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back=iconButton("down","Свернуть плеер",TEXT,Color.TRANSPARENT,48);back.setOnClickListener(v->showPage(previousPage));top.addView(back);
        TextView cap=text("Сейчас играет",14,TEXT,true);cap.setGravity(Gravity.CENTER);top.addView(cap,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton menu=iconButton("more","Действия трека",TEXT,Color.TRANSPARENT,48);
        menu.setOnClickListener(v->{PopupMenu p=new PopupMenu(this,menu);p.getMenu().add("Добавить в плейлист").setOnMenuItemClickListener(i->{Uri u=currentUri();if(u!=null)addToPlaylist(u);return true;});p.getMenu().add("Эквалайзер").setOnMenuItemClickListener(i->{showSound();return true;});p.getMenu().add("Очередь").setOnMenuItemClickListener(i->{showQueue();return true;});p.show();});top.addView(menu);content.addView(top);
        FrameLayout artBox=new FrameLayout(this);LinearLayout.LayoutParams artLp=new LinearLayout.LayoutParams(-1,dp(260));artLp.topMargin=dp(12);artLp.bottomMargin=dp(20);content.addView(artBox,artLp);
        fullCover=coverView();fullCover.setBackground(outlined(PANEL,22));fullCover.setClipToOutline(true);fullCover.setImageResource(R.drawable.coldrain_launcher);
        artBox.addView(fullCover,new FrameLayout.LayoutParams(dp(260),dp(260),Gravity.CENTER));
        playerPage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int width=r-l,height=b-t;if(width<=0||height<=0)return;
            int size=Math.min(width-dp(40),Math.min(dp(400),Math.max(dp(124),height-dp(304))));
            if(size<=0)return;
            if(artBox.getLayoutParams().height!=size){artBox.getLayoutParams().height=size;artBox.requestLayout();}
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)fullCover.getLayoutParams();if(p.width!=size||p.height!=size){p.width=size;p.height=size;fullCover.setLayoutParams(p);}
        });
        LinearLayout info=horizontal();info.setGravity(Gravity.CENTER_VERTICAL);LinearLayout titles=vertical();titles.setGravity(Gravity.CENTER_VERTICAL);
        fullTitle=text("Ничего не играет",23,TEXT,true);fullTitle.setMaxLines(2);fullTitle.setEllipsize(TextUtils.TruncateAt.END);titles.addView(fullTitle);
        fullArtist=text("Выберите композицию",14,MUTED,false);ellipsize(fullArtist);fullArtist.setPadding(0,dp(5),0,0);titles.addView(fullArtist);info.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        favoriteButton=iconButton("heart","В избранное",TEXT,Color.TRANSPARENT,48);favoriteButton.setOnClickListener(v->toggleFavorite());info.addView(favoriteButton);content.addView(info);
        fullSeek=new SeekBar(this);styleSlider(fullSeek);fullSeek.setPadding(dp(3),0,dp(3),0);LinearLayout.LayoutParams seekLp=new LinearLayout.LayoutParams(-1,dp(38));seekLp.topMargin=dp(12);content.addView(fullSeek,seekLp);
        LinearLayout times=horizontal();elapsed=text("0:00",11,MUTED,false);total=text("0:00",11,MUTED,false);total.setGravity(Gravity.END);times.addView(elapsed,new LinearLayout.LayoutParams(0,-2,1));times.addView(total,new LinearLayout.LayoutParams(0,-2,1));content.addView(times);
        LinearLayout controls=horizontal();controls.setGravity(Gravity.CENTER);controls.setPadding(0,dp(10),0,dp(10));
        shuffleButton=iconButton("shuffle","Перемешивание",MUTED,Color.TRANSPARENT,48);shuffleButton.setOnClickListener(v->{if(service!=null){service.toggleShuffle();refreshModes();}});controls.addView(shuffleButton,new LinearLayout.LayoutParams(0,dp(48),1));
        ImageButton prev=iconButton("prev","Предыдущий трек",TEXT,Color.TRANSPARENT,48);prev.setOnClickListener(v->command(()->service.step(-1)));controls.addView(prev,new LinearLayout.LayoutParams(0,dp(48),1));
        fullPlay=iconButton("play","Воспроизвести",TEXT,Color.TRANSPARENT,68);fullPlay.setPadding(dp(19),dp(19),dp(19),dp(19));fullPlay.setBackground(new PlayRing());fullPlay.setOnClickListener(v->toggle());controls.addView(fullPlay,new LinearLayout.LayoutParams(dp(68),dp(68)));
        ImageButton next=iconButton("next","Следующий трек",TEXT,Color.TRANSPARENT,48);next.setOnClickListener(v->command(()->service.step(1)));controls.addView(next,new LinearLayout.LayoutParams(0,dp(48),1));
        repeatButton=iconButton("repeat","Повтор выключен",MUTED,Color.TRANSPARENT,48);repeatButton.setOnClickListener(v->{if(service!=null){service.cycleRepeat();refreshModes();}});controls.addView(repeatButton,new LinearLayout.LayoutParams(0,dp(48),1));content.addView(controls);
        LinearLayout tools=horizontal();tools.setGravity(Gravity.CENTER);
        String[] icons={"equalizer","playlist","timer","queue"};String[] captions={"Эквалайзер","В плейлист","Таймер сна","Очередь"};
        Runnable[] actions={()->showSound(),()->{Uri u=currentUri();if(u!=null)addToPlaylist(u);},()->showSleepTimer(),()->showQueue()};
        for(int i=0;i<icons.length;i++){final int j=i;ImageButton tile=iconButton(icons[i],captions[i],TEXT,Color.TRANSPARENT,48);tile.setBackground(rippleCard(13));tile.setPadding(dp(11),dp(11),dp(11),dp(11));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);if(i>0)lp.leftMargin=dp(10);tools.addView(tile,lp);tile.setOnClickListener(v->actions[j].run());tile.setOnLongClickListener(v->{Toast.makeText(this,captions[j],Toast.LENGTH_SHORT).show();return true;});}content.addView(tools);
        View space=new View(this);content.addView(space,new LinearLayout.LayoutParams(-1,0,1));
        fullSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){if(user)elapsed.setText(format(p));}public void onStartTrackingTouch(SeekBar b){seeking=true;}public void onStopTrackingTouch(SeekBar b){if(service!=null)service.seek(b.getProgress());seeking=false;}});
    }
    private void showQueue(){
        if(service==null)return;ArrayList<Uri> queue=service.queueSnapshot();if(queue.isEmpty()){Toast.makeText(this,"Очередь пуста",Toast.LENGTH_SHORT).show();return;}
        ArrayList<String> labels=new ArrayList<>();for(Uri u:queue){int i=service.indexOf(u);labels.add((u.equals(currentUri())?"▶  ":"")+(i>=0?service.names.get(i):"Недоступный трек"));}
        new android.app.AlertDialog.Builder(this).setTitle("Очередь воспроизведения").setItems(labels.toArray(new String[0]),(d,i)->{if(service!=null){int index=service.indexOf(queue.get(i));if(index>=0)command(()->service.load(index));}}).setNegativeButton("Закрыть",null).show();
    }
    private void showSleepTimer(){
        if(service==null)return;long remaining=service.sleepRemaining();String[] choices={"15 минут","30 минут","45 минут","60 минут","Отключить таймер"};int[] mins={15,30,45,60,0};
        new android.app.AlertDialog.Builder(this).setTitle(remaining>0?"Таймер сна · осталось "+((remaining+59999)/60000)+" мин":"Таймер сна").setItems(choices,(d,i)->{if(service!=null){service.setSleepTimer(mins[i]);Toast.makeText(this,mins[i]==0?"Таймер выключен":"Пауза через "+mins[i]+" мин",Toast.LENGTH_SHORT).show();}}).setNegativeButton("Закрыть",null).show();
    }
    private void showPage(int dest){
        if(dest==PLAYER&&page!=PLAYER)previousPage=page;
        if(dest!=SEARCH){hideKeyboard();if(search!=null&&search.length()>0)search.setText("");filter="";}
        if(dest==SEARCH&&page!=SEARCH){group=null;grouping=0;}
        page=dest;boolean playingPage=dest==PLAYER,libraryVisible=dest==LIBRARY||dest==SEARCH;
        header.setVisibility(playingPage?View.GONE:View.VISIBLE);libraryPage.setVisibility(libraryVisible?View.VISIBLE:View.GONE);settingsPage.setVisibility(dest==SETTINGS?View.VISIBLE:View.GONE);playerPage.setVisibility(playingPage?View.VISIBLE:View.GONE);mini.setVisibility(playingPage?View.GONE:View.VISIBLE);nav.setVisibility(playingPage?View.GONE:View.VISIBLE);
        heading.setText(dest==SETTINGS?"НАСТРОЙКИ":dest==SEARCH?"ПОИСК":"COLDRAIN MUSIC");headerMenu.setImageDrawable(new Symbol(dest==SETTINGS?"back":"menu",TEXT));headerMenu.setContentDescription(dest==SETTINGS?"Назад":"Настройки");headerSearch.setImageDrawable(new Symbol(dest==SEARCH?"close":"search",TEXT));headerSearch.setContentDescription(dest==SEARCH?"Закрыть поиск":"Поиск");
        searchBox.setVisibility(dest==SEARCH?View.VISIBLE:View.GONE);tabs.setVisibility(dest==LIBRARY?View.VISIBLE:View.GONE);
        updateTabs();rebuild();refresh();scheduleTicker();
        if(dest==SEARCH){search.requestFocus();search.post(()->{if(page==SEARCH)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);});}
    }
    private void updateTabs(){for(int i=0;i<tabLabels.length;i++){TextView t=tabLabels[i];if(t!=null){t.setTextColor(i==grouping?BG:MUTED);t.setBackground(i==grouping?accentPill():ripple(Color.TRANSPARENT,22));t.setSelected(i==grouping);}}}
    @Override public void onBackPressed(){if(page==PLAYER){showPage(previousPage);return;}if(page==LIBRARY&&group!=null){group=null;rebuild();return;}if(page!=LIBRARY){showPage(LIBRARY);return;}super.onBackPressed();}
    private static final class Row {final int index;final String title,detail;final Uri art;Row(int i,String t,String d,Uri a){index=i;title=t;detail=d;art=a;}}
    private void rebuild(){
        if(adapter==null)return;rows.clear();int matched=0,totalCount=service==null?0:service.metadata.size();
        boolean playlistPage=page==LIBRARY&&grouping==1;
        if(playlistPage&&group==null){
            rows.add(new Row(-3,"Создать плейлист","Новая подборка",null));
            for(String name:playlists.names()){ArrayList<String> items=playlists.get(name);Uri art=items.isEmpty()?null:Uri.parse(items.get(0));rows.add(new Row(-1,name,items.size()+" треков",art));}
            matched=playlists.names().size();
        }else{
            if(playlistPage&&group!=null)rows.add(new Row(-2,"Назад",group,null));
            if(service!=null){
                if(playlistPage&&group!=null){for(String uri:playlists.get(group)){int i=service.indexOf(Uri.parse(uri));if(i>=0){Library.Track t=service.metadata.get(i);rows.add(new Row(i,t.title,t.artist,t.uri));matched++;}}}
                else for(int i=0;i<service.metadata.size();i++){Library.Track t=service.metadata.get(i);if(page==SEARCH&&!t.searchKey.contains(filter))continue;rows.add(new Row(i,t.title,t.artist,t.uri));matched++;}
            }
        }
        count.setText(scanning?"Поиск музыки…":!scanError.isEmpty()?scanError:playlistPage&&group==null?"Плейлистов: "+matched:"Треков: "+matched+(page==SEARCH?" / "+totalCount:""));
        boolean noRows=rows.isEmpty();list.setVisibility(noRows?View.GONE:View.VISIBLE);empty.setVisibility(noRows?View.VISIBLE:View.GONE);
        boolean noMatch=page==SEARCH&&totalCount>0;
        emptyTitle.setText(scanning?"Ищем музыку…":noMatch?"Ничего не найдено":"Здесь будет ваша музыка");
        emptyText.setText(noMatch?"Попробуйте другое название или имя исполнителя.":checkSelfPermission(readPermission())!=PackageManager.PERMISSION_GRANTED?"Разрешите доступ к аудио или выберите файлы вручную.":"Добавьте музыку или обновите медиатеку.");
        emptyAction.setText(noMatch?"Очистить поиск":"Найти музыку");emptyAction.setOnClickListener(v->{if(noMatch)search.setText("");else requestScan(true);});adapter.notifyDataSetChanged();
    }
    private void playRow(Row row){
        if(service==null||row.art==null)return;
        ArrayList<Uri> queue=new ArrayList<>();
        if(page==LIBRARY&&grouping==1&&group!=null){for(String uri:playlists.get(group)){Uri u=Uri.parse(uri);if(service.indexOf(u)>=0)queue.add(u);}}
        else queue.addAll(service.tracks);
        command(()->service.playQueue(queue,row.art));
    }
    private void createPlaylist(Uri first){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Название плейлиста");input.setSelectAllOnFocus(true);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Новый плейлист").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Создать",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String name=input.getText().toString().trim();if(!playlists.create(name)){input.setError("Введите уникальное название");return;}if(first!=null)playlists.add(name,first.toString());dialog.dismiss();rebuild();}));dialog.show();
    }
    private void addToPlaylist(Uri uri){
        ArrayList<String> names=playlists.names();names.add("＋ Новый плейлист");
        new android.app.AlertDialog.Builder(this).setTitle("Добавить в плейлист").setItems(names.toArray(new String[0]),(d,n)->{if(n==names.size()-1)createPlaylist(uri);else{playlists.add(names.get(n),uri.toString());rebuild();Toast.makeText(this,"Добавлено",Toast.LENGTH_SHORT).show();}}).show();
    }
    private void chooseTracks(String name){
        if(service==null||service.tracks.isEmpty()){Toast.makeText(this,"Сначала добавьте музыку в медиатеку",Toast.LENGTH_SHORT).show();return;}
        ArrayList<Uri> uris=new ArrayList<>(service.tracks);String[] titles=service.names.toArray(new String[0]);boolean[] chosen=new boolean[uris.size()];ArrayList<String> existing=playlists.get(name);
        for(int i=0;i<uris.size();i++)chosen[i]=existing.contains(uris.get(i).toString());
        new android.app.AlertDialog.Builder(this).setTitle("Треки плейлиста").setMultiChoiceItems(titles,chosen,(d,i,on)->chosen[i]=on).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{ArrayList<String> result=new ArrayList<>();for(int i=0;i<uris.size();i++)if(chosen[i])result.add(uris.get(i).toString());playlists.replace(name,result);rebuild();}).show();
    }
    private void rowMenu(View anchor,Row row){
        if(row.index==-3){createPlaylist(null);return;}
        PopupMenu p=new PopupMenu(this,anchor);
        if(row.index>=0&&row.art!=null){
            p.getMenu().add("Добавить в плейлист").setOnMenuItemClickListener(i->{addToPlaylist(row.art);return true;});
            if(page==LIBRARY&&grouping==1&&group!=null)p.getMenu().add("Убрать из плейлиста").setOnMenuItemClickListener(i->{playlists.remove(group,row.art.toString());rebuild();return true;});
        }else if(row.index==-1||row.index==-2){
            String name=row.index==-1?row.title:group;
            p.getMenu().add("Изменить состав").setOnMenuItemClickListener(i->{chooseTracks(name);return true;});
            p.getMenu().add("Удалить плейлист").setOnMenuItemClickListener(i->{new android.app.AlertDialog.Builder(this).setTitle("Удалить «"+name+"»?").setMessage("Музыкальные файлы останутся на устройстве.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{playlists.delete(name);if(name.equals(group))group=null;rebuild();}).show();return true;});
        }
        if(p.getMenu().size()>0)p.show();
    }
    private final class TrackAdapter extends BaseAdapter{
        public int getCount(){return rows.size();}public Object getItem(int p){return rows.get(p);}public long getItemId(int p){return p;}
        public View getView(int p,View convert,ViewGroup parent){
            LinearLayout row;if(convert instanceof LinearLayout)row=(LinearLayout)convert;else{row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(4),dp(3),dp(0),dp(3));row.setMinimumHeight(dp(50));ImageView image=coverView();row.addView(image,new LinearLayout.LayoutParams(dp(40),dp(40)));LinearLayout text=vertical();text.setPadding(dp(10),0,dp(4),0);TextView a=MainActivity.this.text("",15,TEXT,true),b=MainActivity.this.text("",12,MUTED,false);ellipsize(a);ellipsize(b);text.addView(a);text.addView(b);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));ImageButton trailing=iconButton("more","Действия",MUTED,BG,48);trailing.setFocusable(false);TextView duration=MainActivity.this.text("",11,MUTED,false);duration.setGravity(Gravity.END);row.addView(duration,new LinearLayout.LayoutParams(dp(37),-2));row.addView(trailing);}
            Row data=rows.get(p);ImageView image=(ImageView)row.getChildAt(0);LinearLayout txt=(LinearLayout)row.getChildAt(1);TextView a=(TextView)txt.getChildAt(0),b=(TextView)txt.getChildAt(1);TextView duration=(TextView)row.getChildAt(2);ImageView trailing=(ImageView)row.getChildAt(3);duration.setText(data.index>=0&&service!=null&&data.index<service.metadata.size()&&service.metadata.get(data.index).duration>0?format((int)Math.min(Integer.MAX_VALUE,service.metadata.get(data.index).duration)):"");
            boolean active=service!=null&&data.index>=0&&service.selected==data.index;row.setBackground(active?round(PANEL,12):null);
            a.setText(data.title);a.setTextColor(active?TEAL:TEXT);b.setText(data.detail);trailing.setImageDrawable(new Symbol(data.index==-3?"plus":"more",active?TEAL:MUTED));trailing.setOnClickListener(v->rowMenu(v,data));
            image.setTag(data.art);image.setImageDrawable(new Symbol(data.index==-3?"plus":data.index==-2?"back":data.index==-1?"library":"music",TEAL));if(data.art!=null)library.cover(data.art,(key,bitmap)->{if(key.equals(image.getTag()))image.setImageBitmap(bitmap);});
            return row;
        }
    }
    private void command(Runnable r){if(service==null)return;try{startService(new Intent(this,PlaybackService.class));r.run();refresh();scheduleTicker();}catch(RuntimeException e){Toast.makeText(this,"Не удалось запустить воспроизведение",Toast.LENGTH_SHORT).show();}}
    private void toggle(){if(service==null)return;if(service.tracks.isEmpty()){showPage(LIBRARY);requestScan(true);}else command(()->service.toggle());}
    private void refresh(){
        if(service==null||miniTitle==null)return;
        refreshModes();if(page==PLAYER)refreshFavorite();
        if(generation!=service.generation){generation=service.generation;rebuild();}
        int selected=service.selected;boolean playing=service.playing();
        String title=service.title(),artist=selected>=0&&selected<service.metadata.size()?service.metadata.get(selected).artist:"Выберите композицию";
        if(!title.equals(lastTitle)){lastTitle=title;miniTitle.setText(title);fullTitle.setText(title);}
        if(!artist.equals(lastArtist)||!service.status.equals(lastStatus)){lastArtist=artist;lastStatus=service.status;miniArtist.setText(selected<0?"Выберите композицию":artist);fullArtist.setText(selected<0?"Выберите композицию":artist);}
        if(playing!=lastPlaying||selected!=lastSelected){boolean changed=selected!=lastSelected;lastPlaying=playing;lastSelected=selected;setPlayIcon(miniPlay,playing);setPlayIcon(fullPlay,playing);if(changed)updateVisibleSelection();}
        Uri uri=selected>=0&&selected<service.tracks.size()?service.tracks.get(selected):null;
        if(!Objects.equals(uri,coverUri)){coverUri=uri;largeCoverUri=null;miniCover.setImageResource(R.drawable.coldrain_launcher);fullCover.setImageResource(R.drawable.coldrain_launcher);if(uri!=null)library.cover(uri,(key,b)->{if(key.equals(coverUri)){miniCover.setImageBitmap(b);if(!key.equals(largeCoverUri))fullCover.setImageBitmap(b);}});}
        if(page==PLAYER&&uri!=null&&!uri.equals(largeCoverUri)){largeCoverUri=uri;library.coverLarge(uri,(key,b)->{if(key.equals(coverUri)&&key.equals(largeCoverUri))fullCover.setImageBitmap(b);});}
        int duration=service.duration(),pos=service.position();int progress=duration>0?(int)(1000L*pos/duration):0;if(miniProgress.getProgress()!=progress)miniProgress.setProgress(progress);
        if(page==PLAYER&&!seeking){fullSeek.setEnabled(duration>0);if(fullSeek.getMax()!=Math.max(1,duration))fullSeek.setMax(Math.max(1,duration));if(fullSeek.getProgress()!=pos)fullSeek.setProgress(pos);String a=format(pos),b=format(duration);if(!a.contentEquals(elapsed.getText()))elapsed.setText(a);if(!b.contentEquals(total.getText()))total.setText(b);}
    }
    private void updateVisibleSelection(){
        if(list==null||service==null)return;int start=list.getFirstVisiblePosition();
        for(int i=0;i<list.getChildCount();i++){int pos=start+i;if(pos<0||pos>=rows.size())continue;View view=list.getChildAt(i);if(!(view instanceof LinearLayout))continue;LinearLayout row=(LinearLayout)view;
            if(row.getChildCount()<4)continue;Row data=rows.get(pos);boolean active=data.index>=0&&data.index==service.selected;
            row.setBackground(active?round(PANEL,12):null);LinearLayout labels=(LinearLayout)row.getChildAt(1);((TextView)labels.getChildAt(0)).setTextColor(active?TEAL:TEXT);
            ((ImageView)row.getChildAt(3)).setImageDrawable(new Symbol(data.index==-3?"plus":"more",active?TEAL:MUTED));
        }
    }
    private Uri currentUri(){return service!=null&&service.selected>=0&&service.selected<service.tracks.size()?service.tracks.get(service.selected):null;}
    private String favoritesName(){for(String n:playlists.names())if(n.equalsIgnoreCase("Избранное"))return n;return "Избранное";}
    private void toggleFavorite(){Uri uri=currentUri();if(uri==null)return;String name=favoritesName();playlists.create(name);if(playlists.get(name).contains(uri.toString()))playlists.remove(name,uri.toString());else playlists.add(name,uri.toString());refreshFavorite();rebuild();}
    private void refreshFavorite(){Uri uri=currentUri();boolean on=uri!=null&&playlists.get(favoritesName()).contains(uri.toString());if(!Objects.equals(uri,favoriteUri)||on!=favoriteState){favoriteUri=uri;favoriteState=on;favoriteButton.setImageDrawable(new Symbol(on?"heartFill":"heart",on?TEAL:TEXT));favoriteButton.setContentDescription(on?"Убрать из избранного":"В избранное");}}
    private void refreshModes(){
        if(service==null||shuffleButton==null)return;
        int stamp=(service.shuffle?4:0)+service.repeat;if(stamp==modeStamp)return;modeStamp=stamp;
        shuffleButton.setImageDrawable(new Symbol("shuffle",service.shuffle?TEAL:MUTED));shuffleButton.setContentDescription(service.shuffle?"Перемешивание включено":"Перемешивание выключено");shuffleButton.setSelected(service.shuffle);
        repeatButton.setImageDrawable(new Symbol(service.repeat==2?"repeatOne":"repeat",service.repeat==0?MUTED:TEAL));repeatButton.setContentDescription(service.repeat==0?"Повтор выключен":service.repeat==1?"Повтор очереди":"Повтор трека");repeatButton.setSelected(service.repeat!=0);
    }
    private void showSound(){
        if(service==null||service.sound==null){Toast.makeText(this,"Аудиоядро ещё не готово",Toast.LENGTH_SHORT).show();return;}
        SoundEngine engine=service.sound;ScrollView scroll=new ScrollView(this);LinearLayout panel=vertical();panel.setPadding(dp(20),dp(8),dp(20),dp(16));scroll.addView(panel);
        Switch enabled=new Switch(this);enabled.setText("Обработка звука");enabled.setChecked(engine.enabled());panel.addView(enabled,new LinearLayout.LayoutParams(-1,dp(48)));enabled.setOnCheckedChangeListener((v,on)->engine.setEnabled(on));
        if(!engine.hasEq()&&!engine.hasBass()){TextView hint=text("Запустите трек. Доступность эффектов зависит от устройства и аудиовыхода.",14,MUTED,false);hint.setPadding(0,dp(12),0,dp(12));panel.addView(hint);}
        final ArrayList<SeekBar> sliders=new ArrayList<>();final ArrayList<TextView> labels=new ArrayList<>();int low=engine.min(),high=engine.max();
        if(engine.hasEq()){
            if(engine.presets()>0){TextView presets=action("Предустановки звучания",false);panel.addView(presets,new LinearLayout.LayoutParams(-1,dp(48)));presets.setOnClickListener(v->{String[] names=new String[engine.presets()];for(int i=0;i<names.length;i++)names[i]=engine.presetName(i);new android.app.AlertDialog.Builder(this).setTitle("Предустановки").setItems(names,(d,n)->{engine.preset(n);for(int i=0;i<sliders.size();i++)sliders.get(i).setProgress(engine.level(i)-low);}).show();});}
            HorizontalScrollView strip=new HorizontalScrollView(this);strip.setFillViewport(true);strip.setHorizontalScrollBarEnabled(false);LinearLayout bands=horizontal();bands.setGravity(Gravity.CENTER);bands.setPadding(0,dp(12),0,dp(12));strip.addView(bands);panel.addView(strip,new LinearLayout.LayoutParams(-1,-2));
            for(int i=0;i<engine.bands();i++){final int b=i;LinearLayout col=vertical();col.setGravity(Gravity.CENTER);bands.addView(col,new LinearLayout.LayoutParams(dp(58),-2));TextView label=text("",11,TEXT,true);label.setGravity(Gravity.CENTER);col.addView(label);labels.add(label);SeekBar slider=new SeekBar(this);slider.setMax(Math.max(1,high-low));slider.setProgress(Math.max(0,engine.level(i)-low));slider.setProgressTintList(ColorStateList.valueOf(TEAL));slider.setThumbTintList(ColorStateList.valueOf(TEAL));FrameLayout rail=new FrameLayout(this);rail.setClipChildren(false);rail.setClipToPadding(false);col.addView(rail,new LinearLayout.LayoutParams(dp(48),dp(156)));slider.setRotation(-90);rail.addView(slider,new FrameLayout.LayoutParams(dp(152),dp(44),Gravity.CENTER));sliders.add(slider);label.setText(String.format(Locale.ROOT,"%+.1f дБ",engine.level(b)/100f));int freq=engine.frequency(b)/1000;col.addView(text(freq>=1000?String.format(Locale.ROOT,"%.1fk",freq/1000f):String.valueOf(freq),11,MUTED,false));slider.setContentDescription("Полоса "+freq+" Гц");
                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int p,boolean user){if(user)engine.band(b,p+low);label.setText(String.format(Locale.ROOT,"%+.1f дБ",engine.level(b)/100f));}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
            }
        }
        SeekBar bass=new SeekBar(this);if(engine.hasBass()){TextView label=text("Усиление баса · "+engine.strength()/10+"%",14,TEXT,true);panel.addView(label);bass.setMax(100);bass.setProgress(engine.strength()/10);bass.setProgressTintList(ColorStateList.valueOf(TEAL));bass.setThumbTintList(ColorStateList.valueOf(TEAL));panel.addView(bass,new LinearLayout.LayoutParams(-1,dp(48)));bass.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){if(user)engine.bass(p*10);label.setText("Усиление баса · "+p+"%");}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});}
        TextView note=text("Эффекты применяются только к Coldrain Music. При высоких усилениях возможны искажения.",12,MUTED,false);note.setPadding(0,dp(10),0,dp(4));panel.addView(note);
        android.app.AlertDialog dlg=new android.app.AlertDialog.Builder(this).setTitle("Эквалайзер").setView(scroll).setNeutralButton("Сбросить",null).setPositiveButton("Готово",null).create();dlg.setOnShowListener(d->dlg.getButton(-3).setOnClickListener(v->{engine.reset();for(int i=0;i<sliders.size();i++)sliders.get(i).setProgress(engine.level(i)-low);bass.setProgress(0);}));dlg.show();
    }
    private String bandLabel(int mhz,int mb){float hz=mhz/1000f;return String.format(Locale.ROOT,"%s  ·  %+.1f дБ",hz>=1000?String.format(Locale.ROOT,"%.1f кГц",hz/1000):String.format(Locale.ROOT,"%.0f Гц",hz),mb/100f);}
    private String readPermission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
    private void requestScan(boolean ask){
        if(checkSelfPermission(readPermission())!=PackageManager.PERMISSION_GRANTED){if(ask)requestPermissions(new String[]{readPermission()},40);else rebuild();return;}
        if(scanning)return;scanning=true;scanError="";rebuild();
        library.scan((result,error)->{scanning=false;if(error!=null){scanError=error;rebuild();return;}scanned=true;if(service!=null){service.mergeLibrary(result);refresh();}else scanPending=result;rebuild();});
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==40&&results.length>0){if(results[0]==PackageManager.PERMISSION_GRANTED)requestScan(false);else{scanError="Доступ к музыке не предоставлен";rebuild();}}}
    private void pick(){hideKeyboard();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,PICK);}catch(ActivityNotFoundException e){Toast.makeText(this,"Нет приложения для выбора файлов",Toast.LENGTH_SHORT).show();}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=PICK||result!=RESULT_OK||data==null)return;if(service==null){pendingSelection=data;return;}consumeSelection(data);}
    private void consumeSelection(Intent data){ClipData clips=data.getClipData();if(clips!=null){for(int i=0;i<clips.getItemCount();i++)add(clips.getItemAt(i).getUri());}else if(data.getData()!=null)add(data.getData());refresh();if(service.selected<0&&!service.tracks.isEmpty())command(()->service.load(0));}
    private void add(Uri uri){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException e){Toast.makeText(this,"Нет постоянного доступа к файлу",Toast.LENGTH_SHORT).show();return;}String name="Аудиофайл";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}service.add(uri,name);}
    @Override protected void onStart(){super.onStart();started=true;library.setVisible(true);handler.removeCallbacks(delayedUpdate);handler.postDelayed(delayedUpdate,1500);coverUri=null;largeCoverUri=null;bound=bindService(new Intent(this,PlaybackService.class),connection,BIND_AUTO_CREATE);}
    @Override protected void onStop(){started=false;handler.removeCallbacks(delayedUpdate);handler.removeCallbacks(ticker);handler.removeCallbacks(uiRefresh);handler.removeCallbacks(searchDebounce);if(service!=null)service.setUiListener(null);library.setVisible(false);if(bound){unbindService(connection);bound=false;}service=null;super.onStop();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(library!=null&&level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)library.trim(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);updater.close();library.close();super.onDestroy();}
    private void hideKeyboard(){View v=getCurrentFocus();if(v!=null){((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(),0);v.clearFocus();}}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private TextView text(String s,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);t.setIncludeFontPadding(false);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    private void ellipsize(TextView t){t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void styleSlider(SeekBar bar){
        GradientDrawable track=round(0xff2B4148,4);track.setSize(dp(1),dp(4));
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff65C3C5,0xff55E1E5});fill.setCornerRadius(dp(4));fill.setSize(dp(1),dp(4));
        ClipDrawable progress=new ClipDrawable(fill,Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{track,progress});layers.setId(0,android.R.id.background);layers.setId(1,android.R.id.progress);
        for(int i=0;i<2;i++){layers.setLayerHeight(i,dp(4));layers.setLayerGravity(i,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);}
        bar.setProgressDrawable(layers);GradientDrawable knob=round(TEXT,20);knob.setSize(dp(12),dp(12));bar.setThumb(knob);bar.setThumbOffset(dp(6));
    }
    private Drawable accentPill(){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff76D5D6,0xff42BFC4});d.setCornerRadius(dp(22));return new RippleDrawable(ColorStateList.valueOf(0x22000000),d,round(Color.WHITE,22));}
    private GradientDrawable softCard(int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff15272D,0xff0A1418});d.setCornerRadius(dp(radius));d.setStroke(dp(1),0xff2A464D);return d;}
    private Drawable rippleCard(int radius){return new RippleDrawable(ColorStateList.valueOf(0x3065c3c5),softCard(radius),round(Color.WHITE,radius));}
    private static final class Atmosphere extends Drawable{
        final boolean wave;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final Path ribbon=new Path(),edge=new Path(),lower=new Path();
        Shader base,light,glow,lowerFill;Atmosphere(boolean w){wave=w;}
        @Override protected void onBoundsChange(Rect r){super.onBoundsChange(r);float w=r.width(),h=r.height();if(w<=0||h<=0)return;
            base=new LinearGradient(0,0,w,h,new int[]{0xff0A171C,0xff050809,0xff071217},new float[]{0,.48f,1},Shader.TileMode.CLAMP);
            light=new LinearGradient(0,h*.78f,w,h*.94f,new int[]{0x000B2830,0xff123C43,0xff071418},null,Shader.TileMode.CLAMP);
            glow=new LinearGradient(0,0,w,0,new int[]{0x0016646B,0xff398B91,0xff65C3C5,0x2216646B},null,Shader.TileMode.CLAMP);
            lowerFill=new LinearGradient(0,h*.84f,0,h,new int[]{0x003B8990,0xff0A1C22},null,Shader.TileMode.CLAMP);
            edge.reset();edge.moveTo(0,h*.92f);edge.cubicTo(w*.27f,h*.99f,w*.66f,h*.79f,w,h*.82f);
            ribbon.set(edge);ribbon.lineTo(w,h);ribbon.lineTo(0,h);ribbon.close();
            lower.reset();lower.moveTo(0,h*.96f);lower.cubicTo(w*.35f,h,w*.72f,h*.88f,w,h*.87f);lower.lineTo(w,h);lower.lineTo(0,h);lower.close();
        }
        @Override public void draw(Canvas c){Rect r=getBounds();if(base==null)return;int save=c.save();c.translate(r.left,r.top);paint.setStyle(Paint.Style.FILL);paint.setShader(base);c.drawRect(0,0,r.width(),r.height(),paint);
            if(wave){paint.setShader(light);c.drawPath(ribbon,paint);paint.setShader(lowerFill);c.drawPath(lower,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,r.width()/280f));paint.setShader(glow);c.drawPath(edge,paint);}paint.setShader(null);c.restoreToCount(save);}
        @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.OPAQUE;}
    }
    private static final class PlayRing extends Drawable{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);Shader halo,disc,stroke;
        @Override protected void onBoundsChange(Rect r){float x=r.exactCenterX(),y=r.exactCenterY(),rad=Math.min(r.width(),r.height())/2f;if(rad<=0)return;
            halo=new RadialGradient(x,y,rad,new int[]{0x0055D9DF,0x0055D9DF,0x664ACDD1,0x004ACDD1},new float[]{0,.65f,.82f,1},Shader.TileMode.CLAMP);
            disc=new RadialGradient(x,y,rad*.77f,new int[]{0xff0A171C,0xff102B32,0xff1A5058},null,Shader.TileMode.CLAMP);
            stroke=new LinearGradient(r.left,r.top,r.right,r.bottom,new int[]{0xff8DE9E8,0xff2A737A,0xff65D8DC},null,Shader.TileMode.CLAMP);
        }
        @Override public void draw(Canvas c){Rect r=getBounds();float x=r.exactCenterX(),y=r.exactCenterY(),rad=Math.min(r.width(),r.height())/2f;if(halo==null)return;paint.setStyle(Paint.Style.FILL);paint.setShader(halo);c.drawCircle(x,y,rad,paint);paint.setShader(disc);c.drawCircle(x,y,rad*.79f,paint);paint.setShader(stroke);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2,rad*.07f));c.drawCircle(x,y,rad*.79f,paint);paint.setShader(null);}
        @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private GradientDrawable outlined(int color,int radius){GradientDrawable d=round(color,radius);d.setStroke(dp(1),LINE);return d;}
    private Drawable ripple(int color,int radius){return new RippleDrawable(ColorStateList.valueOf(0x3065c3c5),round(color,radius),round(0xffffffff,radius));}
    private TextView action(String s,boolean primary){TextView t=text(s,15,primary?BG:TEAL,true);t.setGravity(Gravity.CENTER);t.setBackground(ripple(primary?TEAL:PANEL,14));t.setFocusable(true);return t;}
    private ImageView iconImage(String s,int color,int size){ImageView i=new ImageView(this);i.setImageDrawable(new Symbol(s,color));i.setScaleType(ImageView.ScaleType.FIT_CENTER);i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return i;}
    private ImageView coverView(){ImageView i=new ImageView(this);i.setBackground(round(SURFACE,10));i.setClipToOutline(true);i.setScaleType(ImageView.ScaleType.CENTER_CROP);i.setImageDrawable(new Symbol("music",TEAL));return i;}
    private ImageButton iconButton(String s,String desc,int color,int bg,int size){ImageButton b=new ImageButton(this);b.setImageDrawable(new Symbol(s,color));b.setBackground(ripple(bg,size/2));int pad=dp(size>=70?23:13);b.setPadding(pad,pad,pad,pad);b.setScaleType(ImageView.ScaleType.FIT_CENTER);b.setContentDescription(desc);b.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));return b;}
    private void setPlayIcon(ImageButton b,boolean p){b.setImageDrawable(new Symbol(p?"pause":"play",b==miniPlay?TEAL:TEXT));b.setContentDescription(p?"Пауза":"Воспроизвести");}
    private String format(int ms){int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    private static final class Symbol extends Drawable{
        final String name;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Symbol(String name,int color){this.name=name;p.setColor(color);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override public void draw(Canvas canvas){Rect r=getBounds();float size=Math.min(r.width(),r.height());if(size<=0)return;int save=canvas.save();canvas.translate(r.centerX()-size/2,r.centerY()-size/2);canvas.scale(size/24f,size/24f);p.setStyle(Paint.Style.STROKE);
            switch(name){
                case "heart":case "heartFill":Path heart=new Path();heart.moveTo(12,20);heart.cubicTo(3,14,1,9,5,5);heart.cubicTo(8,2,11,5,12,7);heart.cubicTo(13,5,16,2,19,5);heart.cubicTo(23,9,21,14,12,20);heart.close();if(name.equals("heartFill"))p.setStyle(Paint.Style.FILL);canvas.drawPath(heart,p);break;
                case "play":p.setStyle(Paint.Style.FILL);poly(canvas,8,4,20,12,8,20);break;
                case "pause":p.setStyle(Paint.Style.FILL);canvas.drawRoundRect(7,5,10,19,1,1,p);canvas.drawRoundRect(14,5,17,19,1,1,p);break;
                case "next":case "prev":if(name.equals("prev")){canvas.translate(24,0);canvas.scale(-1,1);}p.setStyle(Paint.Style.FILL);poly(canvas,5,5,16,12,5,19);canvas.drawRoundRect(18,5,20,19,1,1,p);break;
                case "search":canvas.drawCircle(10,10,6,p);canvas.drawLine(14.5f,14.5f,20,20,p);break;
                case "music":canvas.drawLine(10,18,10,5,p);canvas.drawLine(10,5,19,3,p);canvas.drawLine(19,3,19,15,p);p.setStyle(Paint.Style.FILL);canvas.drawOval(4,15,11,21,p);canvas.drawOval(13,12,20,18,p);break;
                case "library":canvas.drawRoundRect(4,4,8,20,1,1,p);canvas.drawRoundRect(11,4,15,20,1,1,p);canvas.drawLine(18,5,21,19,p);break;
                case "album":canvas.drawCircle(12,12,9,p);canvas.drawCircle(12,12,2,p);break;
                case "settings":canvas.drawCircle(12,12,4,p);canvas.drawCircle(12,12,8,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;canvas.drawLine((float)(12+8*Math.cos(a)),(float)(12+8*Math.sin(a)),(float)(12+10*Math.cos(a)),(float)(12+10*Math.sin(a)),p);}break;
                case "equalizer":for(int i=0;i<3;i++){int x=5+i*7,y=5+i*5;canvas.drawLine(x,3,x,21,p);canvas.drawCircle(x,y,2,p);}break;
                case "shuffle":lines(canvas,3,6,7,6,17,18,21,18);lines(canvas,17,14,21,18,17,22);lines(canvas,3,18,7,18,17,6,21,6);lines(canvas,17,2,21,6,17,10);break;
                case "repeat":case "repeatOne":lines(canvas,4,10,4,6,20,6);lines(canvas,16,2,20,6,16,10);lines(canvas,20,14,20,18,4,18);lines(canvas,8,14,4,18,8,22);if(name.equals("repeatOne")){lines(canvas,11,11,13,9,13,15);}break;
                case "timer":canvas.drawCircle(12,13,8,p);canvas.drawLine(12,13,12,8,p);canvas.drawLine(12,13,15,15,p);canvas.drawLine(9,2,15,2,p);break;
                case "playlist":lines(canvas,3,5,15,5);lines(canvas,3,10,15,10);lines(canvas,3,15,10,15);canvas.drawLine(19,8,19,18,p);canvas.drawLine(19,8,22,10,p);p.setStyle(Paint.Style.FILL);canvas.drawOval(14,16,20,21,p);break;
                case "queue":for(int i=0;i<3;i++){canvas.drawPoint(4,6+i*6,p);canvas.drawLine(9,6+i*6,21,6+i*6,p);}break;
                case "menu":for(int i=0;i<3;i++)canvas.drawLine(4,6+i*6,20,6+i*6,p);break;
                case "plus":canvas.drawLine(5,12,19,12,p);canvas.drawLine(12,5,12,19,p);break;
                case "more":p.setStyle(Paint.Style.FILL);for(int i=0;i<3;i++)canvas.drawCircle(12,5+i*7,1.7f,p);break;
                case "close":canvas.drawLine(6,6,18,18,p);canvas.drawLine(18,6,6,18,p);break;
                case "chevron":lines(canvas,9,5,16,12,9,19);break;
                case "back":lines(canvas,15,5,8,12,15,19);break;
                case "down":lines(canvas,5,9,12,16,19,9);break;
                case "download":canvas.drawLine(12,3,12,16,p);lines(canvas,6,10,12,16,18,10);lines(canvas,4,17,4,21,20,21,20,17);break;
                case "refresh":canvas.drawArc(4,4,20,20,-50,295,false,p);lines(canvas,20,3,20,10,13,10);break;
                default:canvas.drawCircle(12,12,9,p);canvas.drawLine(12,10,12,17,p);canvas.drawPoint(12,7,p);
            }canvas.restoreToCount(save);
        }
        private void lines(Canvas c,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
        private void poly(Canvas c,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();c.drawPath(path,p);}
        @Override public int getIntrinsicWidth(){return 24;}@Override public int getIntrinsicHeight(){return 24;}
        @Override public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}@Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
