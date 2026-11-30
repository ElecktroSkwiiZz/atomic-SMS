package com.jbatomic.sms;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.*;
import org.json.*;

final class AppUpdates {
    private static final String REPO="ElecktroSkwiiZz/atomic-SMS";
    private static final String CERT=BuildConfig.CERT_SHA256;
    private static final String ASSET="atomic-sms.apk";
    private static final long DAY=86400000L, MAX_APK=100L*1024*1024;
    private final MainActivity a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean visible,busy,closed,permissionReturned;
    private File pending;
    private long pendingVersion;
    AppUpdates(MainActivity a){this.a=a;}
    private String t(String f,String e){return Ui.t(f,e);}
    private SharedPreferences prefs(){return a.getSharedPreferences("updates",0);}
    boolean automatic(){return prefs().getBoolean("automatic",true);}
    void setAutomatic(boolean v){prefs().edit().putBoolean("automatic",v).apply();}
    @SuppressWarnings("deprecation")
    private PackageInfo installed() throws Exception{return a.getPackageManager().getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);}
    String versionName(){try{return installed().versionName;}catch(Exception e){return "?";}}
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static boolean trusted(PackageInfo p)throws Exception{
        if(p==null||p.signingInfo==null||p.signingInfo.hasMultipleSigners())return false;
        Signature[] sig=p.signingInfo.getApkContentsSigners();
        return sig!=null&&sig.length==1&&CERT.equals(hex(MessageDigest.getInstance("SHA-256").digest(sig[0].toByteArray())));
    }
    String currentLabel(){try{return versionName()+" • "+(trusted(installed())?t("Signature officielle","Official signature"):t("Version de test non signée officiellement","Unofficial test signature"));}catch(Exception e){return versionName();}}
    void resume(){
        visible=true;
        if(permissionReturned){permissionReturned=false;if(pending!=null&&a.getPackageManager().canRequestPackageInstalls()){install();return;}}
        if(automatic()&&System.currentTimeMillis()-prefs().getLong("last_check",0)>=DAY)check(false);
    }
    void pause(){visible=false;}
    void close(){closed=true;visible=false;worker.shutdownNow();}
    private boolean safeUi(){return !closed&&visible&&!a.isFinishing()&&!a.isDestroyed();}
    private void notice(String text){if(safeUi())Ui.toast(a,text);}
    void check(boolean manual){
        if(!safeUi()||busy)return;
        long local;
        try{
            PackageInfo p=installed();
            if(!trusted(p)){if(manual)notice(t("Installez d’abord la version officielle signée depuis GitHub Releases.","Install the official signed version from GitHub Releases first."));return;}
            local=p.getLongVersionCode();
        }catch(Exception e){if(manual)notice(t("Signature indisponible","Signature unavailable"));return;}
        busy=true;
        if(!manual)prefs().edit().putLong("last_check",System.currentTimeMillis()).apply();
        if(manual)notice(t("Recherche de mise à jour…","Checking for updates…"));
        worker.execute(()->{
            Release release=null;String error=null;
            try{release=find(local);}catch(Exception e){android.util.Log.w("AtomicUpdates","Release check failed",e);error=t("Impossible de vérifier les mises à jour.","Unable to check for updates.");}
            final Release result=release;final String failure=error;
            a.runOnUiThread(()->{
                busy=false;if(!safeUi())return;
                if(failure!=null){if(manual)notice(failure);return;}
                prefs().edit().putLong("last_check",System.currentTimeMillis()).apply();
                if(result==null){if(manual)notice(t("Votre application est à jour.","Your app is up to date."));return;}
                if(!manual&&prefs().getLong("dismissed",0)==result.version)return;
                new AlertDialog.Builder(a).setTitle(t("Mise à jour disponible","Update available"))
                    .setMessage(result.name+"\n"+String.format(Locale.getDefault(),"%.1f Mo",result.size/1048576.0)+"\n\n"+t("Télécharger la version officielle depuis GitHub ? Android demandera une confirmation avant l’installation.","Download the official version from GitHub? Android will ask for confirmation before installation."))
                    .setNegativeButton(t("Plus tard","Later"),(d,w)->prefs().edit().putLong("dismissed",result.version).apply())
                    .setPositiveButton(t("Télécharger","Download"),(d,w)->download(result)).show();
            });
        });
    }
    private static final class Release{
        final long version,size;final String name,url,digest;
        Release(long v,long s,String n,String u,String d){version=v;size=s;name=n;url=u;digest=d;}
    }
    private static HttpURLConnection connect(URL url,boolean asset)throws IOException{
        for(int hops=0;hops<6;hops++){
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443)||
                !(asset?(host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")):host.equals("api.github.com")))
                throw new IOException("Unexpected download host");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent","ATOMIC-SMS-Updater");if(!asset)c.setRequestProperty("Accept","application/vnd.github+json");
            int status=c.getResponseCode();
            if(status>=300&&status<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Redirect missing");url=new URL(url,location);continue;}
            if(status!=200){c.disconnect();throw new IOException("HTTP "+status);}
            return c;
        }
        throw new IOException("Too many redirects");
    }
    private Release find(long local)throws Exception{
        HttpURLConnection c=connect(new URL("https://api.github.com/repos/"+REPO+"/releases?per_page=20"),false);
        JSONArray releases;
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("Release metadata too large");out.write(b,0,n);}
            releases=new JSONArray(out.toString("UTF-8"));
        }finally{c.disconnect();}
        Release best=null;
        for(int i=0;i<releases.length();i++){
            JSONObject r=releases.getJSONObject(i);String tag=r.optString("tag_name");
            if(r.optBoolean("draft")||!tag.matches("sms-v[1-9][0-9]{0,9}"))continue;
            long code=Long.parseLong(tag.substring(5));if(code<=local||(best!=null&&code<=best.version))continue;
            JSONArray assets=r.optJSONArray("assets");if(assets==null)continue;
            for(int j=0;j<assets.length();j++){
                JSONObject asset=assets.getJSONObject(j);long size=asset.optLong("size",0);
                String url="https://github.com/"+REPO+"/releases/download/"+tag+"/"+ASSET;
                if(ASSET.equals(asset.optString("name"))&&url.equals(asset.optString("browser_download_url"))&&size>0&&size<=MAX_APK){
                    best=new Release(code,size,r.optString("name",tag),url,asset.optString("digest",""));break;
                }
            }
        }
        return best;
    }
    private void download(Release release){
        if(!safeUi()||busy)return;
        busy=true;notice(t("Téléchargement de la mise à jour…","Downloading update…"));
        worker.execute(()->{
            File ready=null;String error=null;File temp=null;
            try{
                File dir=new File(a.getCacheDir(),"updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Storage unavailable");
                temp=File.createTempFile("atomic-download-",".apk",dir);
                HttpURLConnection c=connect(new URL(release.url),true);
                MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0;
                try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(temp)){
                    byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        total+=n;if(total>release.size||total>MAX_APK)throw new IOException("Download too large");
                        digest.update(b,0,n);out.write(b,0,n);
                    }
                }finally{c.disconnect();}
                if(total!=release.size)throw new IOException("Incomplete APK");
                if(release.digest.startsWith("sha256:")&&!release.digest.equalsIgnoreCase("sha256:"+hex(digest.digest())))throw new SecurityException("APK checksum mismatch");
                verify(temp,release.version);
                File target=new File(dir,"atomic-sms-"+release.version+".apk");
                if(target.exists()&&!target.delete())throw new IOException("Cannot replace cached update");
                if(!temp.renameTo(target))throw new IOException("Cannot save update");
                ready=target;
            }catch(Exception e){android.util.Log.w("AtomicUpdates","Download or verification failed",e);error=t("Mise à jour refusée ou téléchargement incomplet.","Update rejected or download incomplete.");}
            finally{if(temp!=null&&temp.exists())temp.delete();}
            final File file=ready;final String failure=error;
            a.runOnUiThread(()->{
                busy=false;if(!safeUi())return;
                if(file==null){notice(failure);return;}
                pending=file;pendingVersion=release.version;install();
            });
        });
    }
    @SuppressWarnings("deprecation")
    private void verify(File file,long version)throws Exception{
        PackageInfo old=installed(),p=a.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(!trusted(old)||!trusted(p)||!a.getPackageName().equals(p.packageName)||p.getLongVersionCode()!=version||version<=old.getLongVersionCode())
            throw new SecurityException("Package, signer or version mismatch");
    }
    void returnFromPermission(){permissionReturned=true;}
    private void install(){
        if(!safeUi()||pending==null)return;
        try{
            if(!a.getPackageManager().canRequestPackageInstalls()){
                new AlertDialog.Builder(a).setTitle(t("Autoriser l’installation","Allow installation"))
                    .setMessage(t("Android exige votre autorisation pour installer une mise à jour depuis ATOMIC SMS.","Android requires your permission to install an update from ATOMIC SMS."))
                    .setNegativeButton(t("Annuler","Cancel"),null)
                    .setPositiveButton(t("Ouvrir les réglages","Open settings"),(d,w)->{
                        try{a.startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())),904);}
                        catch(RuntimeException e){notice(t("Réglage indisponible","Setting unavailable"));}
                    }).show();return;
            }
            verify(pending,pendingVersion);
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",pending);
            Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(i);
        }catch(Exception e){notice(t("Installation impossible","Installation unavailable"));}
    }
}
