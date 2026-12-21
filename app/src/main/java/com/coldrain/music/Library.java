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
        final String title, artist, album;
        final long duration;
        Track(Uri u,String t,String a,String b,long d){uri=u;title=clean(t,"Без названия");artist=clean(a,"Неизвестный исполнитель");album=clean(b,"Без альбома");duration=d;}
        static String clean(String s,String fallback){return s==null||s.trim().isEmpty()||"<unknown>".equalsIgnoreCase(s)?fallback:s;}
    }
    interface Result {void accept(ArrayList<Track> tracks,String error);}
    interface Cover {void accept(Uri uri,Bitmap bitmap);}
    private final Context context;
    private final ExecutorService scanner=Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor artwork=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LruCache<Uri,Bitmap> cache=new LruCache<Uri,Bitmap>(4*1024*1024){@Override protected int sizeOf(Uri key,Bitmap b){return b.getAllocationByteCount();}};
    private final Set<Uri> missing=Collections.synchronizedSet(new HashSet<>());
    private volatile boolean closed;
    Library(Context c){context=c.getApplicationContext();}
    void scan(Result callback){
        if(closed)return;
        scanner.execute(()->{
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
    void cover(Uri uri,Cover callback){
        if(closed||uri==null)return;
        Bitmap hit=cache.get(uri);if(hit!=null){callback.accept(uri,hit);return;}if(missing.contains(uri))return;
        artwork.execute(()->{
            if(closed)return;
            Bitmap result=cache.get(uri);
            if(result==null){MediaMetadataRetriever retriever=new MediaMetadataRetriever();
                try{retriever.setDataSource(context,uri);byte[] bytes=retriever.getEmbeddedPicture();
                    if(bytes!=null&&bytes.length<=16*1024*1024){BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>384)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;opts.inPreferredConfig=Bitmap.Config.RGB_565;result=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);}
                }catch(Exception ignored){}finally{try{retriever.release();}catch(Exception ignored){}}
                if(result!=null)cache.put(uri,result);else{if(missing.size()>4096)missing.clear();missing.add(uri);}
            }
            final Bitmap b=result;main.post(()->{if(!closed&&b!=null)callback.accept(uri,b);});
        });
    }
    @Override public void close(){closed=true;scanner.shutdownNow();artwork.shutdownNow();main.removeCallbacksAndMessages(null);cache.evictAll();missing.clear();}
}
