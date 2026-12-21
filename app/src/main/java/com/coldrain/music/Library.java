package com.coldrain.music;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.*;
import android.util.LruCache;
import java.util.*;
import java.util.concurrent.*;

final class Library implements AutoCloseable {
    static final class Track {
        final Uri uri;
        final String title, artist, album, searchKey;
        final long duration;
        Track(Uri u,String t,String a,String b,long d){uri=u;title=clean(t,"Без названия");artist=clean(a,"Неизвестный исполнитель");album=clean(b,"Без альбома");duration=d;searchKey=(title+" "+artist+" "+album).toLowerCase(Locale.ROOT);}
        static String clean(String s,String fallback){return s==null||s.trim().isEmpty()||"<unknown>".equalsIgnoreCase(s)?fallback:s;}
    }
    interface Result {void accept(ArrayList<Track> tracks,String error);}
    interface Cover {void accept(Uri uri,Bitmap bitmap);}
    private final Context context;
    private final ExecutorService scanner=Executors.newSingleThreadExecutor();
    private final ExecutorService artwork=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(4*1024*1024){@Override protected int sizeOf(String key,Bitmap b){return b.getAllocationByteCount();}};
    private final Set<Uri> missing=new HashSet<>();
    private final LinkedHashMap<String,Request> pending=new LinkedHashMap<>();
    private Request running;
    private boolean paused;
    private int epoch;
    private static final class Request {
        final Uri uri;final int size;final String key;final int epoch;
        final ArrayList<Cover> callbacks=new ArrayList<>();
        Request(Uri u,int s,int e){uri=u;size=s;key=u.toString()+"|"+s;epoch=e;}
        void add(Cover c){if(callbacks.size()>=32)callbacks.remove(0);callbacks.add(c);}
    }
    private volatile boolean closed;
    Library(Context c){context=c.getApplicationContext();}
    void scan(Result callback){
        if(closed)return;
        scanner.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ArrayList<Track> rows=new ArrayList<>();
            String error=null;
            Uri collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] columns={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.DURATION};
            try(Cursor c=context.getContentResolver().query(collection,columns,MediaStore.Audio.Media.IS_MUSIC+" != 0",null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){
                if(c==null)throw new IllegalStateException("query");
                while(!closed&&c.moveToNext()){if(Thread.currentThread().isInterrupted())return;rows.add(new Track(ContentUris.withAppendedId(collection,c.getLong(0)),c.getString(1),c.getString(2),c.getString(3),c.getLong(4)));}
            }catch(RuntimeException e){error="Не удалось прочитать медиатеку";rows.clear();}
            final String failure=error;main.post(()->{if(!closed)callback.accept(rows,failure);});
        });
    }
    // All request bookkeeping and bitmap cache access run on the main thread.
    void cover(Uri uri,Cover callback){request(uri,96,callback);}
    void coverLarge(Uri uri,Cover callback){request(uri,384,callback);}
    private void request(Uri uri,int size,Cover callback){
        if(closed||paused||uri==null||missing.contains(uri))return;
        Request r=new Request(uri,size,epoch);Bitmap hit=cache.get(r.key);
        if(hit!=null){callback.accept(uri,hit);return;}
        if(running!=null&&running.epoch==epoch&&running.key.equals(r.key)){running.add(callback);return;}
        Request existing=pending.get(r.key);if(existing!=null){existing.add(callback);return;}
        if(pending.size()>=24){Iterator<Map.Entry<String,Request>> it=pending.entrySet().iterator();while(it.hasNext()){if(it.next().getValue().size==96){it.remove();break;}}if(pending.size()>=24)return;}
        r.add(callback);pending.put(r.key,r);pump();
    }
    private void pump(){
        if(closed||paused||running!=null||pending.isEmpty())return;
        Request next=pending.values().iterator().next();
        for(Request r:pending.values())if(r.size==384){next=r;break;}
        pending.remove(next.key);running=next;final Request job=next;
        artwork.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Bitmap bitmap=decode(job.uri,job.size);main.post(()->complete(job,bitmap));
        });
    }
    private Bitmap decode(Uri uri,int size){
        MediaMetadataRetriever retriever=null;
        try{
            retriever=new MediaMetadataRetriever();retriever.setDataSource(context,uri);byte[] bytes=retriever.getEmbeddedPicture();
            if(bytes==null||bytes.length>16*1024*1024)return null;
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0)return null;
            opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>size&&opts.inSampleSize<(1<<29))opts.inSampleSize*=2;
            opts.inJustDecodeBounds=false;opts.inPreferredConfig=Bitmap.Config.RGB_565;return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        }catch(Exception|OutOfMemoryError ignored){return null;}finally{if(retriever!=null)try{retriever.release();}catch(Exception ignored){}}
    }
    private void complete(Request job,Bitmap bitmap){
        if(running==job)running=null;
        if(!closed&&!paused&&job.epoch==epoch){
            if(bitmap!=null){cache.put(job.key,bitmap);for(Cover c:job.callbacks)c.accept(job.uri,bitmap);}
            else{if(missing.size()>=4096)missing.clear();missing.add(job.uri);}
        }
        job.callbacks.clear();pump();
    }
    void setVisible(boolean visible){
        paused=!visible;
        if(paused){epoch++;pending.clear();if(running!=null)running.callbacks.clear();cache.trimToSize(1024*1024);}
        else pump();
    }
    void trim(boolean severe){cache.trimToSize(severe?0:1024*1024);}
    @Override public void close(){closed=true;epoch++;pending.clear();if(running!=null)running.callbacks.clear();scanner.shutdownNow();artwork.shutdownNow();main.removeCallbacksAndMessages(null);cache.evictAll();missing.clear();}
}
