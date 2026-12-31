package dev.motedeck.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

final class UpdateClient {
    static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final ExecutorService FETCH=Executors.newFixedThreadPool(4);
    static final long DAY=TimeUnit.DAYS.toMillis(1);
    final Context context;
    final SharedPreferences settings;
    UpdateClient(Context c) {
        context=c.getApplicationContext();
        settings=context.getSharedPreferences("updates",Context.MODE_PRIVATE);
    }

    int source() { return ReleaseSources.valid(settings.getInt("mode",0)); }
    boolean auto() { return settings.getBoolean("auto",true); }
    boolean preload() { return settings.getBoolean("preload",true); }
    boolean due() {
        long elapsed=System.currentTimeMillis()-settings.getLong("checked",0);
        return elapsed<0 || elapsed>=DAY;
    }

    private boolean wifi() {
        ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities net=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return net!=null && net.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                net.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    private static void transfer(String address,OutputStream out,long limit,boolean apk) throws Exception {
        URL origin=new URL(address),url=origin;
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(apk?75:12);
        for (int hop=0;hop<5 && ReleaseSources.accepts(origin,url);hop++) {
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            try {
                connection.setConnectTimeout(4500);
                connection.setReadTimeout(apk?12000:5500);
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent","MoteDeck-Android");
                connection.setRequestProperty("Accept-Encoding","identity");
                int response=connection.getResponseCode();
                if (response==301 || response==302 || response==303 || response==307 || response==308) {
                    String location=connection.getHeaderField("Location");
                    if (location==null) break;
                    url=new URL(url,location);
                    continue;
                }
                if (response!=200 || connection.getContentLengthLong()>limit) throw new IOException();
                try (InputStream in=connection.getInputStream()) {
                    byte[] buffer=new byte[16384];
                    long total=0;
                    for (int n;(n=in.read(buffer))!=-1;) {
                        total+=n;
                        if (Thread.currentThread().isInterrupted() || System.nanoTime()>deadline || total>limit)
                            throw new IOException();
                        out.write(buffer,0,n);
                    }
                }
                return;
            } finally { connection.disconnect(); }
        }
        throw new IOException();
    }

    private UpdateManifest read(String address) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        transfer(address,bytes,65536,false);
        return new UpdateManifest(context,bytes.toString(StandardCharsets.UTF_8.name()),new URL(address).getHost());
    }

    private UpdateManifest fetch(int mode) throws Exception {
        CompletionService<UpdateManifest> queue=new ExecutorCompletionService<>(FETCH);
        List<Future<UpdateManifest>> calls=new ArrayList<>();
        for (String address:ReleaseSources.urls(mode,null)) calls.add(queue.submit(()->read(address)));
        UpdateManifest best=null;
        long stop=System.nanoTime()+TimeUnit.SECONDS.toNanos(11);
        try {
            for (int i=0;i<calls.size();i++) {
                Future<UpdateManifest> done=queue.poll(Math.max(0,stop-System.nanoTime()),TimeUnit.NANOSECONDS);
                if (done==null) break;
                try {
                    UpdateManifest m=done.get();
                    if (best==null || m.code>best.code) best=m;
                    // Give other mirrors time to return a more recent signed manifest.
                    long grace=best.newer ? 1800 : 3500;
                    stop=Math.min(stop,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(grace));
                } catch (ExecutionException ignored) { }
            }
        } finally {
            for (Future<?> call:calls) call.cancel(true);
        }
        if (best==null) throw new IOException();
        return best;
    }

    UpdateManifest cached() {
        try {
            String raw=settings.getString("manifest",null);
            return raw==null?null:new UpdateManifest(context,raw,settings.getString("via",""));
        } catch (Exception invalid) { return null; }
    }

    UpdateManifest check(boolean manual) throws Exception {
        UpdateManifest previous=cached();
        UpdateManifest m=previous;
        if (manual || due() || previous==null) {
            int mode=source();
            m=fetch(mode);
            if (mode!=source()) throw new IOException();
            if (previous!=null && previous.code>m.code) m=previous;
            settings.edit().putString("manifest",m.manifest).putString("via",m.via)
                    .putLong("checked",System.currentTimeMillis()).apply();
        }
        if (m.newer && preload() && wifi() && (manual || auto())) {
            try { download(m,false); } catch (Exception ignored) { /* offer manual retry */ }
        }
        return m;
    }

    boolean ready(UpdateManifest m) {
        return UpdateProvider.apk(context).isFile() && m.sha256.equals(settings.getString("downloaded",null));
    }

    String download(UpdateManifest m,boolean explicit) throws Exception {
        File target=UpdateProvider.apk(context);
        if (ready(m)) {
            try {
                m.checkApk(context,target);
                return settings.getString("apkSource","本地缓存");
            } catch (Exception invalid) { settings.edit().remove("downloaded").apply(); }
        }
        int mode=source();
        for (String address : ReleaseSources.downloads(mode,m.version,m.via)) {
            if (mode!=source() || (!explicit && !(preload() && wifi()))) throw new IOException();
            File part=new File(context.getCacheDir(),"incoming.apk");
            try {
                try (OutputStream out=new BufferedOutputStream(new FileOutputStream(part))) {
                    transfer(address,out,m.size,true);
                }
                m.checkApk(context,part);
                if (!part.renameTo(target)) throw new IOException();
                String host=new URL(address).getHost();
                settings.edit().putString("downloaded",m.sha256).putString("apkSource",host).apply();
                return host;
            } catch (Exception invalid) {
                if (part.exists() && !part.delete()) throw new IOException();
            }
        }
        throw new IOException("下载失败或安装包未通过校验");
    }
}
