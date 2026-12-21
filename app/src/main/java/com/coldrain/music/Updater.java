package com.coldrain.music;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class Updater {
    private static final String REPO="valerivanach03-hub/Coldrain-music";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final long MAX=100L*1024*1024;
    private final Activity activity;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private boolean busy,closed;
    Updater(Activity a){activity=a;}
    void close(){closed=true;io.shutdownNow();}
    private void ui(Runnable r){activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())r.run();});}
    void check(boolean manual){
        if(busy||closed)return;
        if(manual && new File(activity.getCacheDir(),"verified-update.apk").isFile()){File cached=new File(activity.getCacheDir(),"verified-update.apk");try{validate(cached);install();return;}catch(Exception e){cached.delete();}}
        if(!manual){android.content.SharedPreferences p=activity.getSharedPreferences("update_check",Context.MODE_PRIVATE);long now=System.currentTimeMillis();String version;try{version=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException e){return;}long last=p.getLong("time",0);if(version.equals(p.getString("version",""))&&now>=last&&now-last<6*60*60*1000L)return;p.edit().putString("version",version).putLong("time",now).apply();}
        busy=true;
        if(manual)toast("Проверка обновлений…");
        io.execute(()->{try{
            HttpURLConnection c=open(API);JSONObject release;
            try{int code=c.getResponseCode();if(code==404){ui(()->{busy=false;if(manual)toast("Опубликованных обновлений пока нет");});return;}if(code!=200)throw new IOException("HTTP "+code);try(InputStream in=c.getInputStream()){ByteArrayOutputStream b=new ByteArrayOutputStream();copy(in,b,1024*1024);release=new JSONObject(new String(b.toByteArray(),StandardCharsets.UTF_8));}}finally{c.disconnect();}
            String tag=release.getString("tag_name"),version=tag.replaceFirst("^v","");
            String current=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
            String notes=release.optString("body","");String asset=null;JSONArray assets=release.getJSONArray("assets");
            if(!release.optBoolean("draft")&&!release.optBoolean("prerelease")&&newer(version,current)){for(int i=0;i<assets.length();i++){JSONObject o=assets.getJSONObject(i);String url=o.optString("browser_download_url");if("Coldrain-Music.apk".equals(o.optString("name"))&&url.startsWith("https://github.com/"+REPO+"/releases/download/")&&o.optLong("size")>0&&o.optLong("size")<=MAX){asset=url;break;}}}
            final String url=asset;ui(()->{busy=false;if(url==null){if(manual)toast("Нет подходящего обновления");return;}new AlertDialog.Builder(activity).setTitle("Обновление "+version).setMessage(notes.length()>4000?notes.substring(0,4000):notes).setNegativeButton("Позже",null).setPositiveButton("Скачать и установить",(d,w)->download(url)).show();});
        }catch(Exception e){ui(()->{busy=false;if(manual)toast("Не удалось проверить обновления");});}});
    }
    private void download(String url){
        if(busy)return;busy=true;toast("Скачивание обновления…");
        io.execute(()->{File temp=new File(activity.getCacheDir(),"update.part");File verified=new File(activity.getCacheDir(),"verified-update.apk");
            try{HttpURLConnection c=open(url);try{if(c.getResponseCode()!=200)throw new IOException("HTTP");try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(temp)){copy(in,out,MAX);}}finally{c.disconnect();}
                validate(temp);if(verified.exists()&&!verified.delete())throw new IOException("cache");if(!temp.renameTo(verified))throw new IOException("rename");
                ui(()->{busy=false;install();});
            }catch(Exception e){temp.delete();ui(()->{busy=false;toast("Обновление отклонено: загрузка, версия или подпись не совпадают");});}
        });
    }
    private void validate(File file)throws Exception{
        PackageManager pm=activity.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo old=pm.getPackageInfo(activity.getPackageName(),flags), next=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(next==null||!old.packageName.equals(next.packageName)||code(next)<=code(old))throw new SecurityException("package/version");
        Signature[] a=Build.VERSION.SDK_INT>=28?old.signingInfo.getApkContentsSigners():old.signatures;
        Signature[] b=Build.VERSION.SDK_INT>=28?next.signingInfo.getApkContentsSigners():next.signatures;
        if(a==null||b==null||a.length==0||!new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))throw new SecurityException("signature");
    }
    private long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private void install(){
        if(!activity.getPackageManager().canRequestPackageInstalls()){permission();return;}
        try{validate(new File(activity.getCacheDir(),"verified-update.apk"));Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);activity.startActivity(i);}catch(Exception e){toast("Установить обновление не удалось");}
    }
    private void permission(){new AlertDialog.Builder(activity).setTitle("Разрешение установки").setMessage("Разрешите установку из Coldrain Music. Вернитесь в приложение и нажмите «Обновления» → установка.").setNegativeButton("Отмена",null).setPositiveButton("Настройки",(d,w)->{try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}catch(ActivityNotFoundException e){toast("Откройте настройки вручную");}}).show();}
    private static HttpURLConnection open(String u)throws IOException{URL url=new URL(u);for(int i=0;i<6;i++){if(!"https".equals(url.getProtocol()))throw new IOException("HTTPS required");String h=url.getHost();if(!h.equals("api.github.com")&&!h.equals("github.com")&&!h.endsWith(".githubusercontent.com"))throw new IOException("Host");HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","Coldrain-Music");int status=c.getResponseCode();if(status>=300&&status<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("redirect");url=new URL(url,location);}else return c;}throw new IOException("redirect limit");}
    private static void copy(InputStream in,OutputStream out,long max)throws IOException{byte[] b=new byte[16384];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max||Thread.currentThread().isInterrupted())throw new IOException("limit");out.write(b,0,n);}}
    static boolean newer(String a,String b){if(a==null||b==null||!a.matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}")||!b.matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}"))return false;String[] x=a.split("\\."),y=b.split("\\.");for(int i=0;i<3;i++){int d=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(d!=0)return d>0;}return false;}
    private void toast(String s){Toast.makeText(activity,s,Toast.LENGTH_LONG).show();}
}
