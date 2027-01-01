package ru.segiter.masterzamer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

final class AppUpdater {
    static final int PERMISSION_REQUEST = 104;
    private static final String REPO = "SeGitEr/top-operators-autumn";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases?per_page=50";
    private static final long MAX_APK = 100L * 1024 * 1024;
    private final Activity activity;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy, closed, awaitingPermission;
    private ProgressDialog progress;
    private int pendingVersion;
    AppUpdater(Activity activity) { this.activity = activity; }
    private boolean alive() { return !closed && !activity.isFinishing() && !activity.isDestroyed(); }
    private void ui(Runnable r) { activity.runOnUiThread(() -> { if (alive()) r.run(); }); }
    private void message(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
    private void finish() { busy = false; if (progress != null) { progress.dismiss(); progress = null; } }
    private void error(String s, boolean show) { ui(() -> { finish(); if (show) new AlertDialog.Builder(activity).setTitle("Обновление").setMessage(s).setPositiveButton("ОК", null).show(); }); }
    private long code(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }
    private boolean preview() { return activity.getPackageName().endsWith(".preview"); }
    private static class Release {
        int code; String version, url, hash; long size;
    }
    void check(boolean manual) {
        if (!alive()) return;
        if (busy) { if (manual) message("Проверка уже выполняется"); return; }
        busy = true;
        if (manual) message("Проверяем обновления…");
        worker.execute(() -> {
            try {
                long installed = code(activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0));
                Release r = findRelease(installed);
                ui(() -> {
                    finish();
                    if (r == null) { if (manual) message("Новых версий нет"); return; }
                    new AlertDialog.Builder(activity).setTitle("Доступно обновление " + r.version)
                        .setMessage("Скачать и установить новую версию без перехода на сайт? Android может запросить разрешение и подтверждение установки.")
                        .setPositiveButton("Обновить", (d,w) -> download(r))
                        .setNegativeButton("Позже", null).show();
                });
            } catch (Exception e) { error("Не удалось проверить обновления. Проверьте подключение к интернету и попробуйте ещё раз.", manual); }
        });
    }
    private Release findRelease(long installed) throws Exception {
        JSONArray releases = new JSONArray(readText(API, 4*1024*1024));
        Pattern tagPattern = Pattern.compile(preview() ? "^master-zamer-test-v(\\d+\\.\\d+\\.(\\d+))$" : "^master-zamer-v(\\d+\\.\\d+\\.(\\d+))$");
        String assetName = preview() ? "Master-Zamer-TEST.apk" : "Master-Zamer.apk";
        Release best = null;
        for (int i=0;i<releases.length();i++) {
            JSONObject rel = releases.getJSONObject(i);
            if (rel.optBoolean("draft") || rel.optBoolean("prerelease") != preview()) continue;
            String tag = rel.optString("tag_name");
            Matcher m = tagPattern.matcher(tag);
            if (!m.matches()) continue;
            int version = Integer.parseInt(m.group(2));
            if (version <= installed || (best != null && version <= best.code)) continue;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets == null) continue;
            for (int j=0;j<assets.length();j++) {
                JSONObject a = assets.getJSONObject(j);
                if (!assetName.equals(a.optString("name")) || !"uploaded".equals(a.optString("state"))) continue;
                String expected = "https://github.com/" + REPO + "/releases/download/" + tag + "/" + assetName;
                long size = a.optLong("size", -1);
                if (!expected.equals(a.optString("browser_download_url")) || size <= 0 || size > MAX_APK) continue;
                String hash = a.optString("digest", "").toLowerCase(Locale.ROOT);
                if (!hash.matches("sha256:[0-9a-f]{64}")) continue;
                Release r = new Release(); r.code=version; r.version=m.group(1); r.url=expected; r.hash=hash.substring(7); r.size=size; best=r;
            }
        }
        return best;
    }
    private HttpsURLConnection connect(String address) throws Exception {
        URL url = new URL(address);
        for (int i=0;i<6;i++) {
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if (!"https".equals(url.getProtocol()) || url.getUserInfo()!=null || (url.getPort()!=-1 && url.getPort()!=443) ||
                !(host.equals("github.com") || host.equals("api.github.com") || host.equals("release-assets.githubusercontent.com") || host.equals("objects.githubusercontent.com"))) throw new IOException("Unexpected host");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false); c.setConnectTimeout(15000); c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent","Master-Zamer-Android"); c.setRequestProperty("Accept","application/vnd.github+json, application/octet-stream");
            int status=c.getResponseCode();
            if (status==301||status==302||status==303||status==307||status==308) { String next=c.getHeaderField("Location"); c.disconnect(); if(next==null)throw new IOException("Redirect"); url=new URL(url,next); continue; }
            if (status!=200) { c.disconnect(); throw new IOException("HTTP "+status); }
            return c;
        }
        throw new IOException("Too many redirects");
    }
    private String readText(String url,int limit) throws Exception {
        HttpsURLConnection c=connect(url);
        try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192]; int n; while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("Response too large");out.write(buf,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }
    private File target(){return new File(activity.getCacheDir(),"master-zamer-update.apk");}
    private void download(Release r) {
        if (busy || !alive()) return;
        busy=true;
        progress=new ProgressDialog(activity);progress.setTitle("Загрузка обновления");progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(100);progress.setCancelable(false);progress.show();
        worker.execute(() -> {
            File tmp=new File(activity.getCacheDir(),"master-zamer-update.part");
            try {
                MessageDigest hash=MessageDigest.getInstance("SHA-256");
                HttpsURLConnection c=connect(r.url);
                long total=0; int last=-1;
                try(InputStream in=c.getInputStream(); FileOutputStream out=new FileOutputStream(tmp)){
                    byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1){total+=n;if(total>r.size||total>MAX_APK)throw new IOException("APK size");hash.update(buf,0,n);out.write(buf,0,n);int pct=(int)(total*100/r.size);if(pct!=last){last=pct;final int p=pct;ui(()->{if(progress!=null)progress.setProgress(p);});}}
                }finally{c.disconnect();}
                if(total!=r.size || !hex(hash.digest()).equals(r.hash))throw new IOException("Checksum");
                if(!matches(tmp,r.code))throw new SecurityException("Signature or package mismatch");
                File dest=target(); if(dest.exists()&&!dest.delete())throw new IOException("Old file");
                if(!tmp.renameTo(dest))throw new IOException("Move");
                ui(()->{finish();pendingVersion=r.code;install();});
            }catch(SecurityException ex){error("Подпись APK не совпадает с установленной версией. Не удаляйте приложение без резервной копии. Для перехода со старой TEST-сборки установите подписанный основной выпуск и восстановите данные.",true);}
            catch(Exception ex){error("Не удалось скачать или проверить APK. Повторите попытку.",true);}
            finally{tmp.delete();}
        });
    }
    private String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private Signature[] signatures(PackageInfo p){
        if(Build.VERSION.SDK_INT>=28)return p.signingInfo==null?null:p.signingInfo.getApkContentsSigners();
        return p.signatures;
    }
    private boolean matches(File file,int version)throws Exception{
        PackageManager pm=activity.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo old=pm.getPackageInfo(activity.getPackageName(),flags), next=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(next==null||!activity.getPackageName().equals(next.packageName)||code(next)!=version||code(next)<=code(old))return false;
        Signature[] a=signatures(old),b=signatures(next);return a!=null&&b!=null&&a.length>0&&a.length==b.length&&new java.util.HashSet<>(Arrays.asList(a)).equals(new java.util.HashSet<>(Arrays.asList(b)));
    }
    private void install(){
        if(!alive()||pendingVersion<=0||!target().exists())return;
        try{
            if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
                awaitingPermission=true;
                new AlertDialog.Builder(activity).setTitle("Разрешение на обновления").setMessage("Разрешите установку приложений из этого источника для Мастер Замер. После возвращения откроется системное окно установки.")
                    .setPositiveButton("Разрешить",(d,w)->{try{activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())),PERMISSION_REQUEST);}catch(Exception e){awaitingPermission=false;message("Не удалось открыть настройки установки");}})
                    .setNegativeButton("Позже",(d,w)->awaitingPermission=false).show();return;
            }
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".updates/update.apk");
            Intent i=new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newRawUri("APK",uri));activity.startActivity(i);
        }catch(Exception e){message("Не удалось запустить системную установку");}
    }
    void permissionReturned(){if(!awaitingPermission)return;awaitingPermission=false;if(Build.VERSION.SDK_INT<26||activity.getPackageManager().canRequestPackageInstalls())install();else message("Установка не разрешена");}
    void close(){closed=true;worker.shutdownNow();if(progress!=null){progress.dismiss();progress=null;}}
}
