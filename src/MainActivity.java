package br.luiz.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.app.PendingIntent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int BG=0xff101827, TILE=0xff233247, FOCUS=0xff326d70, ACCENT=0xff8ff1dd, WHITE=0xfff1f5f9, MUTED=0xffaab8cb;
    private final ArrayList<App> apps=new ArrayList<>();
    private final ArrayList<String> favorites=new ArrayList<>();
    private SharedPreferences prefs;
    private boolean all=false, ready=false, cleaning=false, protecting=false, startupChecked=false;
    private LinearLayout root, content;
    private String restoreKey=null;
    private int columns=4;
    // Favoritos de fábrica (1.4): sempre presentes, mesmo sem o app instalado.
    static final String FAV_UNITV="factory:unitv", FAV_YOUTUBE="factory:youtube";
    static final String UNITV_PKG="com.global.unitviptv";
    static final String LAUNCHER_PKG="br.luiz.launcher", UPDATE_KEY="internal:updates";
    static final String LAUNCHER_URL="https://github.com/luizemsaopaulo/luiz-launcher/releases/latest/download/LuizLauncher.apk";
    // Link permanente do GitHub Releases: sempre aponta para o UniTV.apk da release mais recente.
    static final String UNITV_URL="https://github.com/luizemsaopaulo/unitv-para-tv/releases/latest/download/UniTV.apk";
    // SHA-256 do certificado que assina o UniTV oficial (igual nas versões 4.19.1 e 4.22.0).
    static final String UNITV_CERT="0fd3d98319e7dc05830accaedcc9e2af8f3b89234a21a4d4e5ff5e04fecbb2a7";
    static final String[] YOUTUBE_PKGS={"com.google.android.youtube.tv","com.amazon.firetv.youtube","com.google.android.youtube"};
    static final String ACTION_INSTALL_STATUS="br.luiz.launcher.INSTALL_STATUS";
    private volatile boolean downloadCancel=false;
    private volatile HttpURLConnection downloadConn;
    private boolean installing=false;
    private File pendingApk=null;
    private boolean leftForPermission=false;
    static class App {
        String key, label; ResolveInfo info;
        App(String k,String l,ResolveInfo i){key=k;label=l;info=i;}
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("launcher",MODE_PRIVATE);
        try { JSONArray a=new JSONArray(prefs.getString("favorites","[]")); for(int i=0;i<a.length();i++) favorites.add(a.getString(i)); } catch(Exception ignored){}
        refreshApps();
        normalizeFactoryFavorites();
        prefs.edit().putBoolean("initialized",true).apply();
        deleteTree(new File(getCacheDir(),"unitv")); // restos de um download interrompido
        deleteTree(new File(getCacheDir(),"launcher_update"));deleteTree(new File(getCacheDir(),"catalog_update"));
        ready=true;
        render();
        handleInstallResult(getIntent());
    }
    /** Troca UniTV/YouTube já fixados pelo favorito de fábrica na mesma posição, remove duplicatas e garante os dois. */
    private void normalizeFactoryFavorites(){
        ArrayList<String> next=normalizeFactory(favorites);
        if(!next.equals(favorites)){favorites.clear();favorites.addAll(next);save();}
    }
    static ArrayList<String> normalizeFactory(List<String> current){
        ArrayList<String> next=new ArrayList<>();
        for(String k:current){if(k==null)continue;String f=factoryKeyFor(k);String v=f!=null?f:k;if(!next.contains(v))next.add(v);}
        if(!next.contains(FAV_UNITV))next.add(0,FAV_UNITV);
        if(!next.contains(FAV_YOUTUBE))next.add(next.indexOf(FAV_UNITV)+1,FAV_YOUTUBE);
        return next;
    }
    static String factoryKeyFor(String key){
        if(key==null)return null;
        if(key.equals(FAV_UNITV)||key.equals(FAV_YOUTUBE))return key;
        String p=key.split("/",2)[0];
        if(p.equals(UNITV_PKG))return FAV_UNITV;
        for(String y:YOUTUBE_PKGS)if(p.equals(y))return FAV_YOUTUBE;
        return null;
    }
    private boolean isFavorite(String key){String f=factoryKeyFor(key);return favorites.contains(f!=null?f:key);}
    @Override protected void onResume(){super.onResume(); if(ready){rememberFocus(); refreshApps(); render(); resumeAfterPermission(); if(!installing&&!showInstallIntro()){startupProtection();maybeIntegrationIntro();}}}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i); if(i!=null&&i.hasExtra("install_status")){refreshApps();render();handleInstallResult(i);return;} all=false; refreshApps(); render();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c); rememberFocus(); render();}
    @Override public void onBackPressed(){if(all){all=false; restoreKey="all";render();} else if(!isHomeDefault()) super.onBackPressed();}
    private boolean isHomeDefault(){
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r=getPackageManager().resolveActivity(home,PackageManager.MATCH_DEFAULT_ONLY);
        return r!=null && r.activityInfo!=null && getPackageName().equals(r.activityInfo.packageName);
    }
    private void refreshApps(){
        PackageManager pm=getPackageManager();
        LinkedHashMap<String,App> map=new LinkedHashMap<>();
        for(String cat:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            Intent i=new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for(ResolveInfo r:pm.queryIntentActivities(i,0)){
                if(r.activityInfo==null || getPackageName().equals(r.activityInfo.packageName))continue;
                String p=r.activityInfo.packageName;
                if(map.containsKey(p))continue;
                String k=new ComponentName(p,r.activityInfo.name).flattenToString();
                CharSequence label=r.loadLabel(pm);
                map.put(p,new App(k,label==null?p:label.toString(),r));
            }
        }
        apps.clear();apps.addAll(map.values());
        Collections.sort(apps,new Comparator<App>(){public int compare(App a,App b){return a.label.compareToIgnoreCase(b.label);}});
        // If an app's entry activity changes after an update, retain its favorite by package.
        for(int n=0;n<favorites.size();n++){
            String key=favorites.get(n);
            if(key.startsWith("factory:"))continue;
            if(find(key)==null){
                String p=key.split("/",2)[0];
                for(App a:apps)if(a.key.startsWith(p+"/")){favorites.set(n,a.key);break;}
            }
        }
        save();
    }
    private void save(){JSONArray a=new JSONArray();for(String k:favorites)a.put(k);prefs.edit().putString("favorites",a.toString()).apply();}
    private App find(String key){for(App a:apps)if(a.key.equals(key))return a;return null;}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(12));if(stroke!=0)d.setStroke(dp(3),stroke);return d;}
    private StateListDrawable selector(){StateListDrawable d=new StateListDrawable();d.addState(new int[]{android.R.attr.state_focused},bg(FOCUS,ACCENT));d.addState(new int[]{android.R.attr.state_pressed},bg(FOCUS,WHITE));d.addState(new int[]{},bg(TILE,0));return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    /** Versão instalada, lida do próprio APK: acompanha sozinha as próximas versões. */
    private String versionLabel(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
    private void showVersion(TextView brand){
        String v=versionLabel();if(v==null||v.isEmpty())return;
        String name=brand.getText().toString();
        android.text.SpannableString s=new android.text.SpannableString(name+"  v "+v);
        int from=name.length(),to=s.length(),mode=android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        s.setSpan(new android.text.style.RelativeSizeSpan(0.45f),from,to,mode);
        s.setSpan(new android.text.style.ForegroundColorSpan(MUTED),from,to,mode);
        brand.setText(s);
    }
    private void rememberFocus(){View v=getCurrentFocus();if(v!=null && v.getTag() instanceof String)restoreKey=(String)v.getTag();}
    private void render(){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(24),dp(16),dp(24),dp(16));
        root.setClipToPadding(false);
        LinearLayout head=horizontal();
        TextView brand=text(all?"Todos os aplicativos":"Luiz Launcher",32,WHITE,true);
        if(!all)showVersion(brand);
        head.addView(brand,new LinearLayout.LayoutParams(0,dp(55),1));
        TextView nav=button(all?"Início":"Todos os apps",all?"home":"all",new Runnable(){public void run(){all=!all;restoreKey=null;render();}});
        head.addView(nav,new LinearLayout.LayoutParams(dp(154),dp(44)));
        TextView settings=button("Configurações","settings",new Runnable(){public void run(){settings();}});
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(146),dp(44));sp.leftMargin=dp(10);head.addView(settings,sp);root.addView(head);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(!all);scroll.setClipToPadding(false);
        content=vertical();if(!all)content.setGravity(Gravity.BOTTOM);content.setPadding(0,dp(12),0,dp(10));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        int width=getResources().getConfiguration().screenWidthDp;
        columns=Math.max(3,Math.min(5,(width-48)/185));
        ArrayList<String> visible=new ArrayList<>();
        if(all){ visible.add(UPDATE_KEY); for(App a:apps)visible.add(a.key); }else{
            TextView section=text("Meus favoritos",22,ACCENT,true); content.addView(section);
            TextView hint=text("Fixe os apps que usa sempre. Segure OK para editar.",16,MUTED,false);content.addView(hint);
            for(String key:favorites){if(key.startsWith("factory:")||find(key)!=null)visible.add(key);}
        }
        int count=visible.size()+(all?0:2);
        LinearLayout row=null;
        for(int i=0;i<count;i++){
            if(i%columns==0){row=horizontal();row.setGravity(Gravity.TOP);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(12);content.addView(row,rp);}
            View v=i<visible.size()?keyTile(visible.get(i)):(i==visible.size()?addTile():cleanTile());
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(142),1);lp.rightMargin=dp(9);row.addView(v,lp);
            if(i==count-1){for(int j=(i%columns)+1;j<columns;j++){View empty=new View(this);row.addView(empty,new LinearLayout.LayoutParams(0,dp(1),1));}}
        }
        if(all && count==0) content.addView(text("Nenhum aplicativo disponível.",17,MUTED,false));
        setContentView(root);
        View target=restoreKey==null?null:root.findViewWithTag(restoreKey);
        if(target==null) target=count>0?firstTile():nav;
        if(target!=null)target.requestFocus();
    }
    private View firstTile(){for(int i=0;i<content.getChildCount();i++){View v=content.getChildAt(i);if(v instanceof LinearLayout && ((LinearLayout)v).getChildCount()>0)return ((LinearLayout)v).getChildAt(0);}return null;}
    private TextView button(String label,String key,final Runnable act){TextView v=text(label,16,WHITE,true);v.setGravity(Gravity.CENTER);v.setBackground(selector());v.setFocusable(true);v.setClickable(true);v.setTag(key);v.setOnClickListener(new View.OnClickListener(){public void onClick(View x){act.run();}});return v;}
    private LinearLayout tileBase(String key){LinearLayout v=vertical();v.setGravity(Gravity.CENTER);v.setPadding(dp(8),dp(8),dp(8),dp(8));v.setBackground(selector());v.setFocusable(true);v.setClickable(true);v.setTag(key);return v;}
    private View keyTile(String key){
        if(UPDATE_KEY.equals(key))return updateTile();
        if(FAV_UNITV.equals(key))return factoryTile(FAV_UNITV,"UniTV",drawableRes("unitv"));
        if(FAV_YOUTUBE.equals(key)){
            Drawable icon=null;App y=installedYoutube();
            if(y!=null)try{icon=y.info.loadIcon(getPackageManager());}catch(Exception ignored){}
            return factoryTile(FAV_YOUTUBE,"YouTube",icon!=null?icon:drawableRes("youtube"));
        }
        return tile(find(key));
    }
    private View updateTile(){
        LinearLayout box=tileBase(UPDATE_KEY);
        TextView icon=text("↓",45,ACCENT,true);icon.setGravity(Gravity.CENTER);
        box.addView(icon,new LinearLayout.LayoutParams(-1,dp(64)));
        TextView label=text("Atualizações",18,WHITE,true);label.setGravity(Gravity.CENTER);box.addView(label);
        box.setContentDescription("Central de atualizações manuais");
        box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){restoreKey=UPDATE_KEY;updateMenu();}});
        return box;
    }
    static final String CATALOG_URL="https://raw.githubusercontent.com/luizemsaopaulo/luiz-launcher/main/apps.json";
    static class CatalogApp {
        final String name,pkg,url,cert;
        CatalogApp(String n,String p,String u,String c){name=n;pkg=p;url=u;cert=c;}
    }
    static boolean validCatalogUrl(String url){
        return url.matches("https://github\\.com/luizemsaopaulo/[A-Za-z0-9_.-]+/releases/(latest/download|download/[A-Za-z0-9_.-]+)/[A-Za-z0-9_.-]+\\.apk");
    }
    static ArrayList<CatalogApp> parseCatalog(String raw) throws Exception{
        JSONArray entries=new org.json.JSONObject(raw).getJSONArray("apps");
        if(entries.length()>60)throw new IOException("Catalogo muito grande");
        ArrayList<CatalogApp> result=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        seen.add(LAUNCHER_PKG);seen.add(UNITV_PKG);
        for(int n=0;n<entries.length();n++){
            org.json.JSONObject o=entries.getJSONObject(n);
            if(!o.optBoolean("enabled",true))continue;
            String name=o.getString("name").trim(),pkg=o.getString("package"),url=o.getString("url"),cert=o.getString("certificate_sha256").toLowerCase(Locale.US);
            if(name.isEmpty()||name.length()>80||!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")||pkg.length()>200||!validCatalogUrl(url)||!cert.matches("[0-9a-f]{64}")||!seen.add(pkg))throw new IOException("Entrada invalida ou duplicada");
            result.add(new CatalogApp(name,pkg,url,cert));
        }
        return result;
    }
    private static String readCatalog() throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(CATALOG_URL).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setUseCaches(false);
            c.setRequestProperty("User-Agent","LuizLauncher/1.7");c.setRequestProperty("Cache-Control","no-cache");
            if(c.getResponseCode()!=200)throw new IOException("Catalogo indisponivel");
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){
                byte[] b=new byte[4096];int r;
                while((r=in.read(b))!=-1){if(out.size()+r>65536)throw new IOException("Catalogo muito grande");out.write(b,0,r);}
            }
            return out.toString("UTF-8");
        }finally{c.disconnect();}
    }
    private void updateMenu(){
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setMessage("Buscando lista de aplicativos...");dlg.setIndeterminate(true);dlg.setCancelable(true);dlg.show();
        final java.util.concurrent.atomic.AtomicBoolean canceled=new java.util.concurrent.atomic.AtomicBoolean(false);
        dlg.setOnCancelListener(d->canceled.set(true));
        new Thread(()->{
            ArrayList<CatalogApp> list=new ArrayList<>();boolean online=false;
            try{list=parseCatalog(readCatalog());online=true;}catch(Exception ignored){}
            final ArrayList<CatalogApp> entries=list;final boolean loaded=online;
            runOnUiThread(()->{
                if(canceled.get()||isFinishing()||isDestroyed())return;
                dlg.dismiss();showUpdateMenu(entries,loaded);
            });
        }).start();
    }
    private void showUpdateMenu(final ArrayList<CatalogApp> entries,boolean loaded){
        ArrayList<String> labels=new ArrayList<>();
        labels.add("Baixar Launcher Luiz");labels.add("Baixar UniTV");
        for(CatalogApp app:entries)labels.add("Baixar "+app.name);
        labels.add("Permiss\u00e3o de instala\u00e7\u00e3o");
        new AlertDialog.Builder(this).setTitle(loaded?"Central de atualiza\u00e7\u00f5es":"Atualiza\u00e7\u00f5es (cat\u00e1logo indispon\u00edvel)")
            .setItems(labels.toArray(new String[0]),(d,n)->{
                if(n==labels.size()-1){askInstallPermission(false);return;}
                if(installing){Toast.makeText(this,"J\u00e1 existe um download em andamento.",Toast.LENGTH_SHORT).show();return;}
                final CatalogApp app=n>=2?entries.get(n-2):null;
                new AlertDialog.Builder(this).setTitle(labels.get(n))
                    .setMessage("Baixar do GitHub, conferir o pacote e a assinatura digital antes de instalar?")
                    .setPositiveButton("Baixar e instalar",(a,b)->{if(app==null)startDownload(n==0);else startDownload(false,app);})
                    .setNegativeButton("Cancelar",null).show();
            }).setNegativeButton("Voltar",null).show();
    }
    private String verifyCatalogApk(File apk,CatalogApp app){
        try{
            PackageManager pm=getPackageManager();
            int flags=PackageManager.GET_SIGNATURES;
            if(Build.VERSION.SDK_INT>=28)flags|=PackageManager.GET_SIGNING_CERTIFICATES;
            PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
            if(candidate==null||!app.pkg.equals(candidate.packageName))return "O pacote baixado n\u00e3o corresponde ao cat\u00e1logo.";
            Set<String> expected=Collections.singleton(app.cert);
            if(!expected.equals(signerHashes(candidate)))return "A assinatura digital n\u00e3o confere com o cat\u00e1logo.";
            try{
                PackageInfo installed=pm.getPackageInfo(app.pkg,flags);
                if(!expected.equals(signerHashes(installed)))return "A assinatura n\u00e3o corresponde ao aplicativo instalado.";
                if(!isNewerVersion(installed.versionCode,candidate.versionCode))return "A vers\u00e3o baixada n\u00e3o \u00e9 mais recente.";
            }catch(PackageManager.NameNotFoundException ignored){}
            if(Build.VERSION.SDK_INT>=24&&candidate.applicationInfo!=null&&candidate.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)return "Vers\u00e3o incompat\u00edvel com este Android.";
            return abiProblem(apk,Build.SUPPORTED_ABIS);
        }catch(Exception e){return "N\u00e3o foi poss\u00edvel verificar o APK.";}
    }

    private boolean canInstallUnknown(){
        try{
            if(Build.VERSION.SDK_INT>=26)return getPackageManager().canRequestPackageInstalls();
            return Settings.Secure.getInt(getContentResolver(),Settings.Secure.INSTALL_NON_MARKET_APPS,0)==1;
        }catch(Exception e){return false;}
    }
    private boolean showInstallIntro(){
        if(prefs.getBoolean("install_intro_seen",false))return false;
        if(canInstallUnknown()){prefs.edit().putBoolean("install_intro_seen",true).apply();return false;}
        askInstallPermission(true);return true;
    }
    private void askInstallPermission(final boolean first){
        if(first)prefs.edit().putBoolean("install_intro_seen",true).apply();
        if(canInstallUnknown()){showMessage("Permissão concedida","O Android permite instalar aplicativos pela Launcher Luiz.");return;}
        final String explanation=Build.VERSION.SDK_INT>=26?
            "Ative Permitir desta fonte para o Luiz Launcher e volte. Essa autorização é necessária para instalar os APKs baixados por você.":
            "Ative Fontes desconhecidas em Segurança e volte. Nesta versão do Android a autorização é geral; habilite somente se concordar.";
        new AlertDialog.Builder(this).setTitle("Permitir instalação de atualizações")
            .setMessage(explanation+" A Launcher não pesquisará nem baixará atualizações sozinha.")
            .setPositiveButton("Abrir configuração",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
                Intent i=Build.VERSION.SDK_INT>=26?new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())):new Intent(Settings.ACTION_SECURITY_SETTINGS);
                if(!startSafely(i)&&!startSafely(new Intent(Settings.ACTION_SETTINGS)))showMessage("Configuração indisponível",explanation);
            }})
            .setNegativeButton("Agora não",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){if(first)startupProtection();}})
            .setOnCancelListener(new DialogInterface.OnCancelListener(){public void onCancel(DialogInterface d){if(first)startupProtection();}}).show();
    }
    private Drawable drawableRes(String name){
        try{int id=getResources().getIdentifier(name,"drawable",getPackageName());if(id!=0)return getResources().getDrawable(id);}catch(Exception ignored){}
        return getResources().getDrawable(android.R.drawable.sym_def_app_icon);
    }
    /** YouTube a partir da lista de apps já carregada (sem consulta extra ao sistema). */
    private App installedYoutube(){for(String y:YOUTUBE_PKGS)for(App a:apps)if(a.key.startsWith(y+"/"))return a;return null;}
    private View factoryTile(final String key,String label,Drawable icon){
        LinearLayout box=tileBase(key); ImageView img=new ImageView(this);img.setImageDrawable(icon);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);box.addView(img,new LinearLayout.LayoutParams(dp(64),dp(64)));
        TextView t=text(label,18,WHITE,true);t.setGravity(Gravity.CENTER);t.setMaxLines(2);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);box.addView(t,lp);
        box.setContentDescription(label+", favorito de fábrica");
        box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){restoreKey=key;if(FAV_UNITV.equals(key))openUnitv();else openYoutube();}});
        box.setOnLongClickListener(new View.OnLongClickListener(){public boolean onLongClick(View v){factoryMenu(key);return true;}});
        box.setOnKeyListener(new View.OnKeyListener(){public boolean onKey(View v,int k,KeyEvent e){if(k==KeyEvent.KEYCODE_MENU && e.getAction()==KeyEvent.ACTION_UP){factoryMenu(key);return true;}return false;}});
        return box;
    }
    private void factoryMenu(final String key){
        final String name=FAV_UNITV.equals(key)?"UniTV":"YouTube";
        new AlertDialog.Builder(this).setTitle(name+" • favorito de fábrica").setItems(new String[]{"Abrir","Mover para esquerda","Mover para direita"},new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
            if(n==0){if(FAV_UNITV.equals(key))openUnitv();else openYoutube();return;}
            int i=favorites.indexOf(key);
            if(n==1&&i>0)Collections.swap(favorites,i,i-1);
            else if(n==2&&i>=0&&i<favorites.size()-1)Collections.swap(favorites,i,i+1);
            save();restoreKey=all?restoreKey:key;render();
        }}).setNegativeButton("Cancelar",null).show();
    }
    private View tile(final App a){
        LinearLayout box=tileBase(a.key); ImageView img=new ImageView(this);
        try{img.setImageDrawable(a.info.loadIcon(getPackageManager()));}catch(Exception ignored){img.setImageResource(android.R.drawable.sym_def_app_icon);}
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);box.addView(img,new LinearLayout.LayoutParams(dp(64),dp(64)));
        TextView label=text(a.label+(all && isFavorite(a.key)?"  *":""),18,WHITE,true);label.setGravity(Gravity.CENTER);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);box.addView(label,lp);
        box.setContentDescription(a.label+(isFavorite(a.key)?", favorito":""));
        box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){restoreKey=a.key;open(a);}});
        box.setOnLongClickListener(new View.OnLongClickListener(){public boolean onLongClick(View v){menuFor(a);return true;}});
        box.setOnKeyListener(new View.OnKeyListener(){public boolean onKey(View v,int k,KeyEvent e){if(k==KeyEvent.KEYCODE_MENU && e.getAction()==KeyEvent.ACTION_UP){menuFor(a);return true;}return false;}});
        return box;
    }
    private void menuFor(App a){String f=factoryKeyFor(a.key);if(f!=null)factoryMenu(f);else appMenu(a);}
    private View addTile(){LinearLayout box=tileBase("add");TextView plus=text("+",42,ACCENT,true);plus.setGravity(Gravity.CENTER);box.addView(plus,new LinearLayout.LayoutParams(-1,dp(52)));TextView l=text("Adicionar favorito",16,WHITE,true);l.setGravity(Gravity.CENTER);box.addView(l);box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){chooseFavorite();}});return box;}
    private View cleanTile(){
        LinearLayout box=tileBase("clean");
        TextView icon=text("✦",42,ACCENT,true);icon.setGravity(Gravity.CENTER);
        box.addView(icon,new LinearLayout.LayoutParams(-1,dp(52)));
        TextView title=text("Limpar apps",16,WHITE,true);title.setGravity(Gravity.CENTER);box.addView(title);
        TextView sub=text("Requer root",12,MUTED,false);sub.setGravity(Gravity.CENTER);box.addView(sub);
        box.setContentDescription("Limpar apps, requer root");
        box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){rootCheck();}});
        return box;
    }
    private static class RootResult {
        String output=""; int exit=-1; boolean timeout;
    }
    private RootResult runRoot(String command,long limit){
        final RootResult result=new RootResult();
        java.lang.Process process=null;
        try{
            process=new ProcessBuilder("su","-c",command).redirectErrorStream(true).start();
            final java.io.InputStream stream=process.getInputStream();
            final StringBuilder out=new StringBuilder();
            Thread reader=new Thread(new Runnable(){public void run(){
                try{java.io.BufferedReader br=new java.io.BufferedReader(new java.io.InputStreamReader(stream));
                    String line;while((line=br.readLine())!=null){synchronized(out){if(out.length()<32768)out.append(line).append('\n');}}br.close();
                }catch(Exception ignored){}
            }});
            reader.start();
            long start=android.os.SystemClock.elapsedRealtime();
            while(true){try{result.exit=process.exitValue();break;}catch(IllegalThreadStateException e){
                if(android.os.SystemClock.elapsedRealtime()-start>limit){result.timeout=true;process.destroy();break;}
                Thread.sleep(100);
            }}
            reader.join(1000);
            synchronized(out){result.output=out.toString();}
        }catch(Exception e){result.output=e.toString();}
        finally{if(process!=null)process.destroy();}
        return result;
    }
    private void rootCheck(){
        if(cleaning||protecting)return;cleaning=true;
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setMessage("Verificando root…");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            final RootResult r=runRoot("if [ \"$(id -u)\" = 0 ]; then echo LUIZ_ROOT_OK; else exit 1; fi",20000);
            runOnUiThread(new Runnable(){public void run(){
                cleaning=false;if(isFinishing())return;dlg.dismiss();
                if(r.exit!=0 || !r.output.contains("LUIZ_ROOT_OK")){
                    new AlertDialog.Builder(MainActivity.this).setTitle("Root necessário").setMessage("O acesso root não está disponível ou não foi autorizado. Nenhum arquivo foi removido. Este limpador só funciona com root.").setPositiveButton("OK",null).show();
                }else chooseClean();
            }});
        }}).start();
    }
    private boolean cleanEligible(String p){
        if(p==null||!p.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")||p.equals(getPackageName())||p.equals("app.systemunlocker")||p.equals("moe.shizuku.privileged.api")||p.equals("eu.chainfire.supersu")||p.equals("com.topjohnwu.magisk")||Arrays.asList(PROTECT_PKGS).contains(p))return false;
        try{
            ApplicationInfo info=getPackageManager().getApplicationInfo(p,0);
            if(info.uid<10000||!info.enabled||(info.flags&ApplicationInfo.FLAG_PERSISTENT)!=0)return false;
            if((info.flags&ApplicationInfo.FLAG_SYSTEM)!=0&&!p.equals("com.google.android.youtube.tv"))return false;
            for(ResolveInfo h:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),0))if(h.activityInfo!=null&&p.equals(h.activityInfo.packageName))return false;
            return true;
        }catch(Exception e){return false;}
    }
    private void chooseClean(){
        new AlertDialog.Builder(this).setTitle("Limpeza de aplicativos • Root confirmado")
            .setItems(new String[]{"Somente cache (preserva login)","Cache e dados (redefine aplicativos)"},new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){selectCleanApps(n==1);}})
            .setNegativeButton("Cancelar",null).show();
    }
    private void selectCleanApps(final boolean full){
        final ArrayList<String> pkgs=new ArrayList<>(),names=new ArrayList<>();
        for(App a:apps){
            String p=a.key.split("/",2)[0];
            if(cleanEligible(p)&&!pkgs.contains(p)){pkgs.add(p);names.add(a.label);}
        }
        if(pkgs.isEmpty()){new AlertDialog.Builder(this).setTitle("Nenhum app elegível").setMessage("Apps essenciais, launchers e ferramentas de root são protegidos.").setPositiveButton("OK",null).show();return;}
        final String[] labels=new String[names.size()+1];labels[0]="Selecionar todos os elegíveis";for(int i=0;i<names.size();i++)labels[i+1]=names.get(i);
        final boolean[] selected=new boolean[labels.length];
        new AlertDialog.Builder(this).setTitle(full?"Cache e dados • Selecione apps":"Somente cache • Selecione apps")
            .setMultiChoiceItems(labels,selected,new DialogInterface.OnMultiChoiceClickListener(){public void onClick(DialogInterface d,int n,boolean checked){
                selected[n]=checked;ListView list=((AlertDialog)d).getListView();
                if(n==0){for(int i=1;i<selected.length;i++){selected[i]=checked;list.setItemChecked(i,checked);}}
                else{boolean all=true;for(int i=1;i<selected.length;i++)all&=selected[i];selected[0]=all;list.setItemChecked(0,all);}
            }})
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Continuar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
                final ArrayList<String> targets=new ArrayList<>();StringBuilder description=new StringBuilder();
                for(int i=1;i<selected.length;i++)if(selected[i]&&cleanEligible(pkgs.get(i-1))){targets.add(pkgs.get(i-1));description.append("• ").append(names.get(i-1)).append('\n');}
                if(targets.isEmpty()){Toast.makeText(MainActivity.this,"Nenhum aplicativo selecionado.",Toast.LENGTH_SHORT).show();return;}
                if(full){
                    new AlertDialog.Builder(MainActivity.this).setTitle("Apagar TODOS os dados?")
                        .setMessage("Os aplicativos abaixo voltarão ao estado inicial. Você poderá perder logins, configurações, favoritos internos e downloads. Esta ação não pode ser desfeita. O APK não será desinstalado.\n\n"+description)
                        .setNegativeButton("Cancelar",null).setPositiveButton("Apagar dados",new DialogInterface.OnClickListener(){public void onClick(DialogInterface a,int b){executeFullClean(targets);}}).show();
                }else executeClean(targets);
            }}).show();
    }
    private void executeFullClean(final ArrayList<String> requested){
        if(cleaning||protecting)return;
        final ArrayList<String> targets=new ArrayList<>();for(String p:requested)if(cleanEligible(p))targets.add(p);
        if(targets.isEmpty())return;
        cleaning=true;
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);dlg.setMessage("Redefinindo dados e medindo armazenamento…");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            StringBuilder cmd=new StringBuilder("if [ \"$(id -u)\" != 0 ]; then exit 1; fi; echo LUIZ_ROOT_OK; ");
            cmd.append("size(){ target=$1; total=0; for d in \"/data/data/$target\" \"/storage/emulated/0/Android/data/$target\"; do if [ -L \"$d\" ]; then return 1; fi; if [ -d \"$d\" ]; then value=$(du -sk \"$d\" 2>/dev/null) || return 1; set -- $value; case \"$1\" in ''|*[!0-9]*) return 1;; *) total=$((total+$1));; esac; fi; done; echo $total; }; ");
            for(String pkg:targets){
                cmd.append("p='").append(pkg).append("'; b=$(size \"$p\") || b=''; if [ -n \"$b\" ]; then result=$(pm clear --user 0 \"$p\" 2>&1); rc=$?; if [ \"$rc\" = 0 ] && [ \"$result\" = Success ]; then a=$(size \"$p\") || a=''; if [ -n \"$a\" ]; then echo LUIZ_DATA:$p:$b:$a; else echo LUIZ_DATA_UNKNOWN:$p; fi; else echo LUIZ_DATA_ERROR:$p; fi; else echo LUIZ_DATA_ERROR:$p; fi; ");
            }
            cmd.append("echo LUIZ_DATA_END");
            final RootResult r=runRoot(cmd.toString(),Math.min(180000L,30000L*targets.size()+15000L));
            long before=0,after=0;int successes=0;
            final StringBuilder details=new StringBuilder();
            for(String line:r.output.split("\\r?\\n")){
                try{String[] f=line.split(":");
                    if(line.startsWith("LUIZ_DATA:")){successes++;long b=Long.parseLong(f[2]),a=Long.parseLong(f[3]);before+=b;after+=a;details.append(f[1]).append(": ").append(formatSpace(b)).append(" → ").append(formatSpace(a)).append('\n');}
                    else if(line.startsWith("LUIZ_DATA_UNKNOWN:"))details.append(f[1]).append(": dados redefinidos, medição não confirmada\n");
                    else if(line.startsWith("LUIZ_DATA_ERROR:"))details.append(f[1]).append(": falha ou não confirmado\n");
                }catch(Exception ignored){}
            }
            final long b=before,a=after,freed=Math.max(0,b-a);
            final int n=successes;
            final boolean complete=r.exit==0&&!r.timeout&&r.output.contains("LUIZ_ROOT_OK")&&r.output.contains("LUIZ_DATA_END")&&n==targets.size();
            runOnUiThread(new Runnable(){public void run(){
                cleaning=false;if(isFinishing())return;dlg.dismiss();
                String msg="Aplicativos com redefinição e medição confirmadas: "+n+"/"+targets.size()+"\n\n"+details;
                if(n>0)msg+="\nAntes: "+formatSpace(b)+"\nDepois: "+formatSpace(a)+"\nRedução medida: "+formatSpace(freed);
                if(!complete)msg="Operação parcial ou não confirmada.\n\n"+msg;
                if(complete&&n>0)recordClean(freed);
                new AlertDialog.Builder(MainActivity.this).setTitle(complete?"Dados redefinidos":"Verifique o resultado").setMessage(msg).setPositiveButton("OK",null).show();
            }});
        }}).start();
    }
    private void executeClean(final ArrayList<String> requested){
        if(cleaning||protecting)return;final ArrayList<String> packages=new ArrayList<>();for(String p:requested)if(cleanEligible(p))packages.add(p);if(packages.isEmpty())return;cleaning=true;
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setMessage("Medindo e limpando cache real…");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            StringBuilder cmd=new StringBuilder("if [ \"$(id -u)\" != 0 ]; then exit 1; fi; echo LUIZ_ROOT_OK; errors=0; ");
            for(String pkg:packages){
                if(!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))continue;
                for(String path:new String[]{"/data/data/"+pkg+"/cache","/storage/emulated/0/Android/data/"+pkg+"/cache"}){
                    cmd.append("d='").append(path).append("'; if [ -d \"$d\" ] && [ ! -L \"$d\" ]; then ")
                        .append("before=$(du -sk \"$d\" 2>/dev/null) || before=''; set -- $before; b=$1; ")
                        .append("case \"$b\" in ''|*[!0-9]*) errors=$((errors+1));; *) ")
                        .append("for f in \"$d\"/* \"$d\"/.[!.]* \"$d\"/..?*; do if [ -e \"$f\" ] || [ -L \"$f\" ]; then rm -rf -- \"$f\" || errors=$((errors+1)); fi; done; ")
                        .append("after=$(du -sk \"$d\" 2>/dev/null) || after=''; set -- $after; a=$1; case \"$a\" in ''|*[!0-9]*) errors=$((errors+1));; *) echo LUIZ_MEASURE:$b:$a;; esac;; esac; fi; ");
                }
            }
            cmd.append("echo LUIZ_ERRORS:$errors");
            final RootResult r=runRoot(cmd.toString(),Math.min(180000L,30000L*packages.size()+15000L));
            long before=0,after=0;int measured=0,errors=0;
            for(String line:r.output.split("\\r?\\n")){
                try{if(line.startsWith("LUIZ_MEASURE:")){String[] f=line.split(":");before+=Long.parseLong(f[1]);after+=Long.parseLong(f[2]);measured++;}
                    else if(line.startsWith("LUIZ_ERRORS:"))errors=Integer.parseInt(line.substring(12));
                }catch(Exception ignored){}
            }
            final long b=before,a=after,freed=Math.max(0,b-a);
            final boolean complete=r.exit==0&&!r.timeout&&r.output.contains("LUIZ_ROOT_OK")&&r.output.contains("LUIZ_ERRORS:")&&errors==0;
            final int n=measured;
            runOnUiThread(new Runnable(){public void run(){
                cleaning=false;if(isFinishing())return;dlg.dismiss();
                String msg;
                if(n==0){msg="Nenhuma pasta de cache foi medida. Espaço recuperado não confirmado.";}
                else{msg="Antes: "+formatSpace(b)+"\nDepois: "+formatSpace(a)+"\nRedução medida do cache: "+formatSpace(freed)+"\n\nSomente as pastas de cache selecionadas foram limpas. Logins, bancos de dados e downloads foram preservados.";}
                if(!complete)msg="Atenção: operação incompleta ou não confirmada.\n\n"+msg;
                if(complete&&n>0)recordClean(freed);
                new AlertDialog.Builder(MainActivity.this).setTitle(complete&&n>0?"Resultado medido":"Limpeza não confirmada").setMessage(msg).setPositiveButton("OK",null).show();
            }});
        }}).start();
    }
    private void recordClean(long kb){
        try{JSONArray old=new JSONArray(prefs.getString("clean_history","[]"));JSONArray next=new JSONArray();next.put(new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale.getDefault()).format(new java.util.Date())+" • "+formatSpace(kb));for(int i=0;i<Math.min(19,old.length());i++)next.put(old.getString(i));prefs.edit().putString("clean_history",next.toString()).apply();}catch(Exception ignored){}
    }
    private void cleanHistory(){StringBuilder list=new StringBuilder();try{JSONArray a=new JSONArray(prefs.getString("clean_history","[]"));for(int i=0;i<a.length();i++)list.append(a.getString(i)).append("\n");}catch(Exception ignored){}new AlertDialog.Builder(this).setTitle("Histórico de limpeza medida").setMessage(list.length()==0?"Nenhuma limpeza confirmada.":list.toString()).setPositiveButton("OK",null).show();}
    private String formatSpace(long kb){return kb<1024?kb+" KB":String.format(java.util.Locale.getDefault(),"%.2f MB",kb/1024.0);}
    private void open(App a){try{Intent i=new Intent(Intent.ACTION_MAIN);i.setComponent(ComponentName.unflattenFromString(a.key));i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);}catch(Exception e){Toast.makeText(this,"Não foi possivel abrir "+a.label,Toast.LENGTH_SHORT).show();}}
    private void chooseFavorite(){
        final ArrayList<App> candidates=new ArrayList<>();for(App a:apps)if(!isFavorite(a.key))candidates.add(a);
        if(candidates.isEmpty()){Toast.makeText(this,"Todos os aplicativos já estão fixados.",Toast.LENGTH_SHORT).show();return;}
        String[] labels=new String[candidates.size()];for(int j=0;j<labels.length;j++)labels[j]=candidates.get(j).label;
        new AlertDialog.Builder(this).setTitle("Adicionar favorito").setItems(labels,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){App a=candidates.get(n);favorites.add(a.key);save();all=false;restoreKey=a.key;render();}}).setNegativeButton("Cancelar",null).show();
    }
    private void appMenu(final App a){
        final boolean pinned=favorites.contains(a.key);
        final String[] list=pinned?new String[]{"Abrir","Remover dos favoritos","Mover para esquerda","Mover para direita"}:new String[]{"Abrir","Fixar nos favoritos"};
        new AlertDialog.Builder(this).setTitle(a.label).setItems(list,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
            if(n==0){open(a);return;}
            int i=favorites.indexOf(a.key);
            if(n==1){if(pinned)favorites.remove(a.key);else favorites.add(a.key);}
            else if(n==2 && i>0)Collections.swap(favorites,i,i-1);
            else if(n==3 && i>=0 && i<favorites.size()-1)Collections.swap(favorites,i,i+1);
            save();restoreKey=pinned && n==1?"add":a.key;render();
        }}).setNegativeButton("Cancelar",null).show();
    }
    private static final String[] PROTECT_NAMES={"NetService","LSSA Service","RSSHub","Setting Assistant","AssistTools","SystemGuard","Core RSS","BackUp","Domain","Android Tools","AndroidSub Processes","Launcher original"};
    private static final String[] PROTECT_PKGS={"com.android.netservice","com.lssa.service","com.hopper.rsshub.stb","com.android.assistant.setting.iknew","com.assisttools","com.systemguard.android","com.core.rss","com.soft.backup","com.android.domain","com.android.tools","com.androidsub.processes","com.droidlogic.mboxlauncher"};
    private boolean profileMatches(){
        return "dolphin-fvd-p1".equals(android.os.Build.DEVICE)
            && "sun8iw7p1".equals(android.os.Build.HARDWARE)
            && "Allwinner/dolphin_fvd_p1/dolphin-fvd-p1:7.0/NRD91N/20240220105038:eng/test-keys".equals(android.os.Build.FINGERPRINT);
    }
    private int bootNumber(){if(android.os.Build.VERSION.SDK_INT<24)return -1;try{return Settings.Global.getInt(getContentResolver(),"boot_count",-1);}catch(Exception e){return -1;}}
    private void startupProtection(){
        if(startupChecked)return;startupChecked=true;
        if(!profileMatches()||!isHomeDefault())return;
        if(!prefs.getBoolean("protection_asked",false)){
            new AlertDialog.Builder(this).setTitle("Proteção do sistema")
                .setMessage("Perfil de TV Box reconhecido. Deseja verificar e bloquear os componentes investigados uma vez por inicialização, com root? Nenhum arquivo será apagado. Não haverá serviço permanente.")
                .setPositiveButton("Ativar e verificar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){prefs.edit().putBoolean("protection_asked",true).putBoolean("protection_auto",true).apply();runProtection(false,-1);}})
                .setNegativeButton("Agora não",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){prefs.edit().putBoolean("protection_asked",true).apply();}}).show();
            return;
        }
        int boot=bootNumber();
        if(prefs.getBoolean("protection_auto",false)&&(boot<0||boot!=prefs.getInt("protection_boot",-2)))runProtection(true,-1);
    }
    private void protectionMenu(){
        if(!profileMatches()){new AlertDialog.Builder(this).setTitle("Perfil não validado").setMessage("Este modelo ou firmware ainda não foi auditado. Nenhum componente será desativado automaticamente.").setPositiveButton("OK",null).show();return;}
        final boolean auto=prefs.getBoolean("protection_auto",false);
        String last=prefs.getString("protection_last","Nenhuma verificação confirmada.");
        String[] options={"Verificar e bloquear agora",auto?"Desligar verificação automática":"Ativar verificação na inicialização","Restaurar componente","Último relatório"};
        new AlertDialog.Builder(this).setTitle("Proteção • "+(auto?"Automática":"Manual")).setItems(options,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
            if(n==0)runProtection(false,-1);
            else if(n==1){
                prefs.edit().putBoolean("protection_auto",!auto).putBoolean("protection_asked",true).apply();
                if(!auto)runProtection(false,-1);else Toast.makeText(MainActivity.this,"Verificação automática desativada.",Toast.LENGTH_SHORT).show();
            }else if(n==2)restoreMenu();
            else new AlertDialog.Builder(MainActivity.this).setTitle("Último relatório").setMessage(prefs.getString("protection_last","Nenhuma verificação confirmada.")).setPositiveButton("OK",null).show();
        }}).setNegativeButton("Voltar",null).show();
    }
    private void restoreMenu(){
        new AlertDialog.Builder(this).setTitle("Restaurar componente").setItems(PROTECT_NAMES,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,final int idx){
            new AlertDialog.Builder(MainActivity.this).setTitle("Restaurar "+PROTECT_NAMES[idx]+"?").setMessage("Isso reabilita o componente se instalado e desliga o bloqueio automático para ele não ser desativado de novo.").setNegativeButton("Cancelar",null).setPositiveButton("Restaurar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface a,int b){prefs.edit().putBoolean("protection_auto",false).apply();runProtection(false,idx);}}).show();
        }}).setNegativeButton("Cancelar",null).show();
    }
    private void runProtection(final boolean silent,final int restore){
        if(protecting||cleaning)return;
        if(!profileMatches()||!isHomeDefault()){if(!silent)Toast.makeText(this,"Use o Luiz Launcher como tela inicial no firmware validado.",Toast.LENGTH_LONG).show();return;}
        protecting=true;
        final android.app.ProgressDialog dlg;
        if(silent)dlg=null;
        else{dlg=new android.app.ProgressDialog(this);dlg.setMessage("Verificando componentes com root…");dlg.setCancelable(false);dlg.show();}
        new Thread(new Runnable(){public void run(){
            StringBuilder cmd=new StringBuilder("if [ \"$(id -u)\" != 0 ]; then exit 1; fi; echo LUIZ_ROOT_OK; installed=$(pm list packages --user 0) || exit 2; enabled=$(pm list packages -e --user 0) || exit 2; ");
            for(int i=0;i<PROTECT_PKGS.length;i++){
                if(restore>=0&&restore!=i)continue;
                String pkg=PROTECT_PKGS[i],line="package:"+pkg;
                cmd.append("if ! printf '%s\\n' \"$installed\" | grep -F -x -q '").append(line).append("'; then echo LP:").append(i).append(":ABSENT; else ");
                if(restore>=0){
                    cmd.append("pm enable --user 0 ").append(pkg).append(" >/dev/null 2>&1; if pm list packages -e --user 0 | grep -F -x -q '").append(line).append("'; then echo LP:").append(i).append(":RESTORED; else echo LP:").append(i).append(":ERROR; fi; ");
                }else{
                    cmd.append("if ! printf '%s\\n' \"$enabled\" | grep -F -x -q '").append(line).append("'; then echo LP:").append(i).append(":ALREADY; else pm disable-user --user 0 ").append(pkg).append(" >/dev/null 2>&1; if pm list packages -d --user 0 | grep -F -x -q '").append(line).append("'; then am force-stop --user 0 ").append(pkg).append(" >/dev/null 2>&1; echo LP:").append(i).append(":BLOCKED; else echo LP:").append(i).append(":ERROR; fi; fi; ");
                }
                cmd.append("fi; ");
            }
            cmd.append("echo LUIZ_PROTECTION_END");
            final RootResult r=runRoot(cmd.toString(),60000);
            final StringBuilder report=new StringBuilder();
            int blocked=0,already=0,missing=0,fail=0,restored=0,seen=0;
            for(String line:r.output.split("\\r?\\n")){if(!line.startsWith("LP:"))continue;try{
                String[] fields=line.split(":");int idx=Integer.parseInt(fields[1]);String state=fields[2],label;
                if("BLOCKED".equals(state)){blocked++;label="Bloqueado";}
                else if("ALREADY".equals(state)){already++;label="Já desativado";}
                else if("ABSENT".equals(state)){missing++;label="Não instalado";}
                else if("RESTORED".equals(state)){restored++;label="Restaurado";}
                else{fail++;label="Falha";}
                seen++;report.append(PROTECT_NAMES[idx]).append(": ").append(label).append('\n');
            }catch(Exception ignored){}}
            final boolean complete=r.exit==0&&!r.timeout&&r.output.contains("LUIZ_ROOT_OK")&&r.output.contains("LUIZ_PROTECTION_END")&&fail==0&&seen==(restore>=0?1:PROTECT_PKGS.length);
            final String summary=(complete?"Verificação concluída.":"Verificação incompleta ou sem root autorizado.")+"\nBloqueados: "+blocked+" • Já desativados: "+already+" • Ausentes: "+missing+(restore>=0?" • Restaurados: "+restored:"")+"\n\n"+report.toString();
            runOnUiThread(new Runnable(){public void run(){
                protecting=false;if(isFinishing())return;if(dlg!=null)dlg.dismiss();
                prefs.edit().putString("protection_last",summary).apply();
                if(complete&&restore<0){int b=bootNumber();if(b>=0)prefs.edit().putInt("protection_boot",b).apply();}
                rememberFocus();refreshApps();render();
                if(!silent)new AlertDialog.Builder(MainActivity.this).setTitle("Proteção do sistema").setMessage(summary).setPositiveButton("OK",null).show();
                else if(!complete)Toast.makeText(MainActivity.this,"Proteção: verificação não confirmada.",Toast.LENGTH_LONG).show();
            }});
        }}).start();
    }

    // 1.6: integração permanente é opcional, com root explícito e perfil conservador.
    private static final String SYS_DEST="/system/app/LuizLauncher";
    private boolean integrating=false;
    private boolean integrationProfile(){
        return Build.VERSION.SDK_INT==25 && "rk322x_box".equals(Build.DEVICE)
            && "Android/rk322x_box/rk322x_box:7.1.2/NHG47K/rv.1.0.20251114:userdebug/test-keys".equals(Build.FINGERPRINT);
    }
    private boolean isSystemLauncher(){
        return (getApplicationInfo().flags & (ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
    }
    private void maybeIntegrationIntro(){
        if(!integrationProfile() || prefs.getBoolean("integration_intro_16",false) || installing || protecting || cleaning)return;
        prefs.edit().putBoolean("integration_intro_16",true).apply();
        if(!suAvailable() || isSystemLauncher())return;
        new AlertDialog.Builder(this).setTitle("Modo de instalação")
            .setMessage("A Luiz Launcher foi instalada normalmente. Se desejar que ela permaneça após uma restauração de fábrica comum, você pode verificar a integração ao sistema. Nada será alterado sem sua confirmação.")
            .setPositiveButton("Ver opções",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){integrationMenu();}})
            .setNegativeButton("Manter normal",null).show();
    }
    private void integrationMenu(){
        boolean system=isSystemLauncher();
        String status=system?"A launcher já é reconhecida como aplicativo de sistema.":"A launcher está instalada normalmente.";
        if(new File(SYS_DEST+"/LuizLauncher.apk").isFile()&&!system)status+="\nUma cópia de sistema já está preparada; a classificação será conferida após reiniciar.";
        String msg=status+"\n\nTela inicial padrão: "+(isHomeDefault()?"Luiz Launcher":"Outro launcher")+
            "\n\nInstalação normal funciona sem root. Integração permanente depende do firmware e permite preservar a cópia de sistema numa restauração comum. A escolha da tela inicial pode voltar ao padrão do fabricante; favoritos personalizados não sobrevivem à restauração. A launcher original será preservada.";
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Integração ao sistema").setMessage(msg).setNegativeButton("Voltar",null);
        if(!system&&!new File(SYS_DEST+"/LuizLauncher.apk").isFile())b.setPositiveButton("Verificar compatibilidade",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){checkIntegration();}});
        b.setNeutralButton("Tela inicial padrão",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}});
        b.show();
    }
    // Nenhuma tentativa de contornar verificação de integridade, alterar boot ou liberar partição protegida.
    private String integrationPreflight(String path){
        return "if [ \"$(id -u)\" != 0 ]; then echo ROOT_DENIED; exit 10; fi; "+
        "if [ \"$(getprop ro.build.fingerprint)\" != 'Android/rk322x_box/rk322x_box:7.1.2/NHG47K/rv.1.0.20251114:userdebug/test-keys' ]; then echo PROFILE_CHANGED; exit 11; fi; "+
        "case \"$(getprop ro.boot.verifiedbootstate)\" in ''|orange) ;; *) echo VERIFIED_BOOT; exit 12;; esac; "+
        "case \"$(getprop ro.boot.veritymode)\" in ''|disabled) ;; *) echo VERITY_ENABLED; exit 13;; esac; "+
        "if ! grep -q '^/dev/block/platform/30020000.rksdmmc/by-name/system /system ext4 ro,' /proc/mounts && ! grep -q '^/dev/block/mmcblk0p13 /system ext4 ro,' /proc/mounts; then echo SYSTEM_LAYOUT_UNSUPPORTED; exit 14; fi; "+
        "if [ ! -f '"+path+"' ] || [ ! -d /system/app ] || [ -e "+SYS_DEST+" ]; then echo SOURCE_OR_DESTINATION_UNSUPPORTED; exit 15; fi; "+
        "for cmd in cmp restorecon mount sync; do command -v \"$cmd\" >/dev/null 2>&1 || { echo TOOL_UNAVAILABLE; exit 16; }; done; echo LUIZ_PREFLIGHT_OK; ";
    }
    private boolean validIntegrationSource(String p){
        return p!=null&&p.matches("/data/app/[A-Za-z0-9_./=-]+\\.apk")&&!p.contains("..")&&(getApplicationInfo().splitSourceDirs==null||getApplicationInfo().splitSourceDirs.length==0);
    }
    private void checkIntegration(){
        if(integrating||protecting||cleaning)return;
        if(!suAvailable()){showMessage("Instalação normal","Root não encontrado. A Luiz Launcher continuará funcionando normalmente; nenhuma alteração no sistema.");return;}
        if(!integrationProfile()){showMessage("Firmware não validado","Este modelo ainda não possui perfil de integração permanente aprovado. Você pode continuar usando a launcher normalmente, mesmo tendo root. Nenhuma alteração foi realizada.");return;}
        final String path=getApplicationInfo().sourceDir;
        if(!validIntegrationSource(path)){showMessage("Origem incompatível","A instalação atual não é um APK comum. Nenhuma alteração foi realizada.");return;}
        try{if(new android.os.StatFs("/system").getAvailableBytes()<new File(path).length()+16*1024*1024L){showMessage("Espaço insuficiente","Não há espaço de segurança suficiente em /system.");return;}}catch(Exception e){showMessage("Verificação indisponível","Não foi possível consultar o espaço do sistema.");return;}
        integrating=true;
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);dlg.setMessage("Verificando root e partição (somente leitura).");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            final RootResult r=runRoot(integrationPreflight(path),25000);
            runOnUiThread(new Runnable(){public void run(){
                integrating=false;try{dlg.dismiss();}catch(Exception ignored){}if(isFinishing())return;
                if(r.exit!=0||!r.output.contains("LUIZ_PREFLIGHT_OK")){showMessage("Não foi possível integrar","Root não autorizado ou partição incompatível. A launcher continua normal. Nenhuma alteração foi feita.\n"+r.output.trim());return;}
                new AlertDialog.Builder(MainActivity.this).setTitle("Confirmar integração permanente")
                    .setMessage("A checagem de leitura foi aprovada para este firmware. A operação fará uma cópia do APK em /system e restaurará a partição para somente leitura. Não removerá a launcher original e não reiniciará a Box.\n\nModificar o sistema envolve risco de inicialização; prossiga apenas se tiver um backup/firmware de recuperação. A escolha da tela inicial após restauração depende do fabricante.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Integrar ao sistema",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){writeIntegration(path);}}).show();
            }});
        }}).start();
    }
    private void writeIntegration(final String path){
        if(integrating||protecting||cleaning||!integrationProfile()||!validIntegrationSource(path))return;
        integrating=true;final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);dlg.setMessage("Copiando e verificando a launcher no sistema.");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            // O destino não pode existir previamente. A cópia passa por um diretório temporário
            // exclusivo, é comparada byte a byte e só então promovida para o destino final.
            String cmd=integrationPreflight(path)+
              "dest="+SYS_DEST+"; stage=/system/app/.LuizLauncher-stage-$$; rw=0; created=0; committed=0; stageMade=0; "+
              "cleanup(){ if [ \"$stageMade\" = 1 ] && [ -d \"$stage\" ]; then rm -f \"$stage/LuizLauncher.apk\"; rmdir \"$stage\"; fi; "+
              "if [ \"$created\" = 1 ] && [ \"$committed\" = 0 ]; then rm -f \"$dest/LuizLauncher.apk\"; rmdir \"$dest\"; fi; "+
              "if [ \"$rw\" = 1 ]; then sync; mount -o remount,ro /system && grep -q ' /system ext4 ro,' /proc/mounts && echo LUIZ_SYSTEM_RO || echo LUIZ_RESTORE_RO_FAILED; fi; }; trap cleanup EXIT; "+
              "if [ -e \"$stage\" ]; then echo STAGE_EXISTS; exit 20; fi; "+
              "rw=1; if ! mount -o remount,rw /system || ! grep -q ' /system ext4 rw,' /proc/mounts; then echo REMOUNT_BLOCKED; exit 21; fi; "+
              "if ! mkdir \"$stage\"; then echo STAGE_FAILED; exit 22; fi; stageMade=1; if ! cat '"+path+"' > \"$stage/LuizLauncher.apk\" || ! cmp -s '"+path+"' \"$stage/LuizLauncher.apk\"; then echo COPY_FAILED; exit 22; fi; "+
              "if ! chown 0:0 \"$stage\" \"$stage/LuizLauncher.apk\" || ! chmod 755 \"$stage\" || ! chmod 644 \"$stage/LuizLauncher.apk\" || [ -e \"$dest\" ]; then echo PREPARE_FAILED; exit 23; fi; "+
              "if ! mv \"$stage\" \"$dest\"; then echo MOVE_FAILED; exit 24; fi; created=1; "+
              "if ! restorecon -R \"$dest\" || ! cmp -s '"+path+"' \"$dest/LuizLauncher.apk\"; then echo VERIFY_FAILED; exit 25; fi; "+
              "sync; committed=1; echo LUIZ_COPY_OK; exit 0";
            final RootResult r=runRoot(cmd,120000);
            runOnUiThread(new Runnable(){public void run(){
                integrating=false;try{dlg.dismiss();}catch(Exception ignored){}if(isFinishing())return;
                if(r.exit==0&&r.output.contains("LUIZ_COPY_OK")&&r.output.contains("LUIZ_SYSTEM_RO")){
                    showMessage("Cópia de sistema preparada","APK copiado e conferido. A partição voltou ao modo somente leitura. Reinicie manualmente quando desejar e volte a esta tela para verificar a classificação como aplicativo de sistema. Não restaure de fábrica como teste sem backup.");
                }else showMessage("Integração não confirmada","Não reinicie nem tente novamente se houver falha ao restaurar o modo somente leitura ou se a operação expirou. A instalação normal permanece. Peça uma verificação pelo ADB.\n"+r.output.trim());
            }});
        }}).start();
    }

    private void settings(){
        String[] labels={"Definir como tela inicial","Wi-Fi","Configurações do Android","Sobre o Luiz Launcher","Histórico de limpeza","Proteção do sistema","Integração ao sistema"};
        new AlertDialog.Builder(this).setTitle("Configurações").setItems(labels,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
            if(n==6){integrationMenu();return;}
            if(n==5){protectionMenu();return;}
            if(n==4){cleanHistory();return;}
            if(n==3){new AlertDialog.Builder(MainActivity.this).setTitle("Luiz Launcher "+versionLabel()).setMessage("Launcher nativo, sem anúncios e sem rastreamento. Atualizações manuais na seção Todos os apps. Consulta o catalogo ao abrir Atualizacoes e baixa somente quando você pede um download. Favoritos salvos somente neste aparelho.").setPositiveButton("OK",null).show();return;}
            String action=n==0?Settings.ACTION_HOME_SETTINGS:n==1?Settings.ACTION_WIFI_SETTINGS:Settings.ACTION_SETTINGS;
            try{startActivity(new Intent(action));}catch(Exception e){try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception ignored){Toast.makeText(MainActivity.this,"Configuracao indisponível neste aparelho.",Toast.LENGTH_SHORT).show();}}
        }}).setNegativeButton("Voltar",null).show();
    }

    // ======================= 1.4: UniTV, YouTube, download e instalação =======================
    private Intent launchIntentFor(String pkg){
        PackageManager pm=getPackageManager();Intent i=null;
        boolean tv=pm.hasSystemFeature("android.software.leanback");
        try{if(tv)i=pm.getLeanbackLaunchIntentForPackage(pkg);}catch(Exception ignored){}
        if(i==null)try{i=pm.getLaunchIntentForPackage(pkg);}catch(Exception ignored){}
        if(i==null&&!tv)try{i=pm.getLeanbackLaunchIntentForPackage(pkg);}catch(Exception ignored){}
        if(i!=null)i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
    private boolean startSafely(Intent i){if(i==null)return false;try{startActivity(i);return true;}catch(Exception e){return false;}}
    /** Verifica a instalação só no clique: abre se existir, senão oferece o download. */
    private void openUnitv(){
        if(startSafely(launchIntentFor(UNITV_PKG)))return;
        if(installing){Toast.makeText(this,"O UniTV já está sendo baixado ou instalado.",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("UniTV não está instalado")
            .setMessage("Deseja baixar e instalar a versão mais recente do UniTV? O arquivo vem do GitHub do projeto unitv-para-tv e é conferido antes da instalação.")
            .setPositiveButton("Baixar e instalar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){startUnitvDownload();}})
            .setNegativeButton("Cancelar",null).show();
    }
    private void openYoutube(){
        PackageManager pm=getPackageManager();
        String[] order=pm.hasSystemFeature("android.software.leanback")?YOUTUBE_PKGS:new String[]{"com.google.android.youtube","com.google.android.youtube.tv","com.amazon.firetv.youtube"};
        for(String p:order)if(startSafely(launchIntentFor(p)))return;
        final boolean tv=pm.hasSystemFeature("android.software.leanback");
        final boolean amazon=pm.hasSystemFeature("amazon.hardware.fire_tv");
        String store=amazon?"a Amazon Appstore":"a Google Play Store";
        String app=amazon?"YouTube (Fire TV)":tv?"YouTube for Android TV":"YouTube";
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("YouTube não está instalado")
            .setMessage("Instale o app \""+app+"\" pela loja oficial do aparelho ("+store+"). Se o aparelho não tiver loja oficial, use a loja indicada pelo fabricante da TV Box. Por segurança, o Luiz Launcher não baixa o YouTube de outras fontes.")
            .setNegativeButton("OK",null);
        final Intent market=amazon?new Intent(Intent.ACTION_VIEW,Uri.parse("amzn://apps/android?p=com.amazon.firetv.youtube"))
            :new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+(tv?"com.google.android.youtube.tv":"com.google.android.youtube"))).setPackage("com.android.vending");
        market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if(market.resolveActivity(pm)!=null)b.setPositiveButton("Abrir a loja",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){if(!startSafely(market))Toast.makeText(MainActivity.this,"Não foi possível abrir a loja.",Toast.LENGTH_SHORT).show();}});
        b.show();
    }
    static void deleteTree(File f){if(f==null||!f.exists())return;File[] c=f.listFiles();if(c!=null)for(File x:c)deleteTree(x);f.delete();}
    private static boolean allowedHost(String host){
        if(host==null)return false;host=host.toLowerCase(Locale.US);
        return host.equals("github.com")||host.endsWith(".githubusercontent.com");
    }
    private void startUnitvDownload(){startDownload(false);}
    private void startDownload(final boolean launcher){startDownload(launcher,null);}
    private void startDownload(final boolean launcher,final CatalogApp app){
        if(installing)return;installing=true;downloadCancel=false;
        final String name=app!=null?app.name:(launcher?"Launcher Luiz":"UniTV"), asset=app!=null?"CatalogApp.apk":(launcher?"LuizLauncher.apk":"UniTV.apk");
        final File dir=new File(getCacheDir(),app!=null?"catalog_update":(launcher?"launcher_update":"unitv"));deleteTree(dir);dir.mkdirs();
        final File part=new File(dir,asset+".part"),apk=new File(dir,asset);
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setTitle("Baixando "+name);dlg.setMessage("Conectando ao GitHub…");
        dlg.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);dlg.setIndeterminate(true);dlg.setProgressNumberFormat(null);
        dlg.setCancelable(true);dlg.setCanceledOnTouchOutside(false);
        dlg.setButton(DialogInterface.BUTTON_NEGATIVE,"Cancelar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){cancelDownload();}});
        dlg.setOnCancelListener(new DialogInterface.OnCancelListener(){public void onCancel(DialogInterface d){cancelDownload();}});
        dlg.show();
        new Thread(new Runnable(){public void run(){
            String error=null;
            try{
                fetch(app!=null?app.url:(launcher?LAUNCHER_URL:UNITV_URL),part,new Fetch(){
                    public boolean canceled(){return downloadCancel;}
                    public void connection(HttpURLConnection c){downloadConn=c;}
                    public void progress(long done,long total){postProgress(dlg,done,total);}
                    public long freeSpace(){return dir.getUsableSpace();}
                });
            }catch(FetchError e){if(!downloadCancel)error=e.getMessage();}
            finally{downloadConn=null;}
            if(error==null&&!downloadCancel){
                if(!part.renameTo(apk))error="Não foi possível salvar o arquivo baixado.";
                else{runOnUiThread(new Runnable(){public void run(){if(!isFinishing()){dlg.setIndeterminate(true);dlg.setMessage("Conferindo o arquivo…");}}});error=app!=null?verifyCatalogApk(apk,app):(launcher?verifyLauncherApk(apk):verifyUnitvApk(apk));}
            }
            final String err=error;final boolean canceled=downloadCancel;
            runOnUiThread(new Runnable(){public void run(){
                try{dlg.dismiss();}catch(Exception ignored){}
                if(canceled||err!=null){deleteTree(dir);installing=false;}
                if(isFinishing())return;
                if(canceled){Toast.makeText(MainActivity.this,"Download cancelado.",Toast.LENGTH_SHORT).show();return;}
                if(err!=null){showMessage("Download / atualização de "+name,err);return;}
                if(launcher||app!=null)installWithAndroid(apk);else chooseInstallMethod(apk);
            }});
        }}).start();
    }
    interface Fetch{boolean canceled();void connection(HttpURLConnection c);void progress(long done,long total);long freeSpace();}
    static class FetchError extends Exception{FetchError(String m){super(m);}}
    /** Baixa por HTTPS direto para o arquivo (sem guardar o APK na RAM), seguindo só redirecionamentos do GitHub. Java puro, testável fora do Android. */
    static long fetch(String address,File part,Fetch cb) throws FetchError{
        HttpURLConnection c=null;InputStream in=null;FileOutputStream out=null;
        try{
            URL url=new URL(address);int code=0;
            for(int hop=0;;hop++){
                if(!"https".equals(url.getProtocol())||!allowedHost(url.getHost()))throw new FetchError("O download foi redirecionado para um endereço que não é do GitHub e foi bloqueado.");
                c=(HttpURLConnection)url.openConnection();cb.connection(c);
                c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setUseCaches(false);
                c.setRequestProperty("User-Agent","LuizLauncher/1.7 (Android)");c.setRequestProperty("Accept-Encoding","identity");
                if(cb.canceled())return -1;
                code=c.getResponseCode();
                if(code>=300&&code<400){
                    String loc=c.getHeaderField("Location");c.disconnect();
                    if(loc==null||hop>=5)throw new FetchError("O GitHub respondeu de forma inesperada. Tente novamente mais tarde.");
                    url=new URL(url,loc);continue;
                }
                break;
            }
            if(code==404)throw new FetchError("O APK não foi encontrado no GitHub. O link pode estar temporariamente indisponível. Tente novamente mais tarde.");
            if(code!=200)throw new FetchError("O GitHub respondeu com o código "+code+". Tente novamente mais tarde.");
            long total=-1;try{total=Long.parseLong(c.getHeaderField("Content-Length"));}catch(Exception ignored){}
            if(total>0&&cb.freeSpace()<total*2+(10L<<20))throw new FetchError("Espaço insuficiente no aparelho para baixar e instalar o aplicativo.");
            in=c.getInputStream();out=new FileOutputStream(part);
            byte[] buf=new byte[16384];long done=0,lastUi=0;int r;
            while(!cb.canceled()&&(r=in.read(buf))!=-1){
                out.write(buf,0,r);done+=r;if(done>536870912L||cb.freeSpace()<10485760L)throw new FetchError("Limite de tamanho ou espaco livre atingido.");
                long now=System.nanoTime()/1000000L;
                if(now-lastUi>300){lastUi=now;cb.progress(done,total);}
            }
            if(cb.canceled())return -1;
            out.getFD().sync();cb.progress(done,total);
            if(total>0&&done!=total)throw new FetchError("O download foi interrompido antes de terminar ("+mb(done)+" de "+mb(total)+"). Verifique a internet e tente novamente.");
            if(done<1024)throw new FetchError("O arquivo recebido está vazio ou incompleto.");
            return done;
        }catch(FetchError e){throw e;}
        catch(java.net.UnknownHostException e){throw new FetchError("Sem conexão com a internet. Verifique o Wi-Fi ou o cabo de rede e tente novamente.");}
        catch(java.net.ConnectException e){throw new FetchError("Não foi possível conectar ao GitHub. Verifique a internet e tente novamente.");}
        catch(java.net.SocketTimeoutException e){throw new FetchError("A conexão ficou lenta demais e o download foi interrompido. Tente novamente.");}
        catch(javax.net.ssl.SSLException e){throw new FetchError("Não foi possível criar uma conexão segura (HTTPS). Confira se a data e a hora do aparelho estão corretas.");}
        catch(Exception e){throw new FetchError(cb.canceled()?"cancelado":"O download foi interrompido. Verifique a internet e tente novamente.");}
        finally{
            try{if(out!=null)out.close();}catch(Exception ignored){}
            try{if(in!=null)in.close();}catch(Exception ignored){}
            if(c!=null)c.disconnect();
        }
    }
    private void cancelDownload(){downloadCancel=true;final HttpURLConnection c=downloadConn;if(c!=null)new Thread(new Runnable(){public void run(){try{c.disconnect();}catch(Exception ignored){}}}).start();}
    private static String mb(long b){return String.format(Locale.getDefault(),"%.1f MB",b/1048576.0);}
    private void postProgress(final android.app.ProgressDialog dlg,final long done,final long total){
        runOnUiThread(new Runnable(){public void run(){
            if(isFinishing()||!dlg.isShowing())return;
            if(total>0){dlg.setIndeterminate(false);dlg.setMax(1000);dlg.setProgress((int)(done*1000/total));dlg.setMessage(mb(done)+" de "+mb(total));}
            else dlg.setMessage(mb(done)+" baixados");
        }});
    }
    private void showMessage(String title,String msg){new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK",null).show();}
    static String sha256(byte[] data){
        try{byte[] h=java.security.MessageDigest.getInstance("SHA-256").digest(data);StringBuilder sb=new StringBuilder();for(byte x:h)sb.append(String.format(Locale.US,"%02x",x&0xff));return sb.toString();}catch(Exception e){return "";}
    }
    /** Confere pacote, assinatura, versão mínima do Android e processador. Retorna null se estiver tudo certo. */
    private String verifyUnitvApk(File f){
        try{
            PackageManager pm=getPackageManager();
            int flags=PackageManager.GET_SIGNATURES;if(Build.VERSION.SDK_INT>=28)flags|=0x08000000; // GET_SIGNING_CERTIFICATES
            PackageInfo pi=pm.getPackageArchiveInfo(f.getAbsolutePath(),flags);
            if(pi==null)return "O arquivo baixado está corrompido ou não é um aplicativo Android válido. Nada foi instalado.";
            if(!UNITV_PKG.equals(pi.packageName))return "O arquivo baixado não é o UniTV esperado. Nada foi instalado.";
            ArrayList<Signature> sigs=new ArrayList<>();
            if(Build.VERSION.SDK_INT>=28&&pi.signingInfo!=null){
                Signature[] a=pi.signingInfo.hasMultipleSigners()?pi.signingInfo.getApkContentsSigners():pi.signingInfo.getSigningCertificateHistory();
                if(a!=null)sigs.addAll(Arrays.asList(a));
            }
            if(sigs.isEmpty()&&pi.signatures!=null)sigs.addAll(Arrays.asList(pi.signatures));
            boolean ok=false;for(Signature s:sigs)if(UNITV_CERT.equals(sha256(s.toByteArray())))ok=true;
            if(!ok)return "A assinatura digital do arquivo não confere com a do UniTV oficial. Por segurança, nada foi instalado.";
            if(Build.VERSION.SDK_INT>=24&&pi.applicationInfo!=null&&pi.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)
                return "Esta versão do UniTV exige uma versão mais nova do Android do que a deste aparelho.";
            return abiProblem(f,Build.SUPPORTED_ABIS);
        }catch(Exception e){return "Não foi possível conferir o arquivo baixado. Nada foi instalado.";}
    }
    private static boolean isLauncherApk(File apk){return "LuizLauncher.apk".equals(apk.getName());}
    private String installPackage(File apk){
        if(isLauncherApk(apk))return LAUNCHER_PKG;
        if("UniTV.apk".equals(apk.getName()))return UNITV_PKG;
        PackageInfo pi=getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),0);
        if(pi==null)throw new IllegalArgumentException("APK invalido");
        return pi.packageName;
    }
    private String installName(File apk){try{String pkg=installPackage(apk);return LAUNCHER_PKG.equals(pkg)?"Launcher Luiz":UNITV_PKG.equals(pkg)?"UniTV":pkg;}catch(Exception e){return "aplicativo";}}
    /** Compara os assinantes atuais com os da própria instalação, sem confiar em uma chave fornecida pelo download. */
    private static Set<String> signerHashes(PackageInfo pi){
        Set<String> hashes=new HashSet<>();
        Signature[] signers=null;
        if(Build.VERSION.SDK_INT>=28&&pi.signingInfo!=null)signers=pi.signingInfo.getApkContentsSigners();
        if(signers==null||signers.length==0)signers=pi.signatures;
        if(signers!=null)for(Signature sig:signers){String h=sha256(sig.toByteArray());if(!h.isEmpty())hashes.add(h);}
        return hashes;
    }
    static boolean isNewerVersion(int installed,int downloaded){return downloaded>installed;}
    private String verifyLauncherApk(File apk){
        try{
            PackageManager pm=getPackageManager();
            int flags=PackageManager.GET_SIGNATURES;
            if(Build.VERSION.SDK_INT>=28)flags|=PackageManager.GET_SIGNING_CERTIFICATES;
            PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
            PackageInfo current=pm.getPackageInfo(getPackageName(),flags);
            if(candidate==null||!LAUNCHER_PKG.equals(candidate.packageName))return "O arquivo não é um APK válido da Launcher Luiz.";
            Set<String> expected=signerHashes(current);
            if(expected.isEmpty()||!expected.equals(signerHashes(candidate)))return "A assinatura do APK não corresponde à instalação atual. Nada foi instalado.";
            if(!isNewerVersion(current.versionCode,candidate.versionCode))return "A versão baixada não é mais recente que a instalada. Nenhuma alteração foi feita.";
            if(Build.VERSION.SDK_INT>=24&&candidate.applicationInfo!=null&&candidate.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)return "A atualização exige uma versão mais recente do Android.";
            return abiProblem(apk,Build.SUPPORTED_ABIS);
        }catch(Exception e){return "Não foi possível conferir a atualização da Launcher. Nada foi instalado.";}
    }
    static String abiProblem(File f,String[] supported) throws IOException{
        TreeSet<String> abis=new TreeSet<>();
        java.util.zip.ZipFile z=new java.util.zip.ZipFile(f);
        try{Enumeration<? extends java.util.zip.ZipEntry> e=z.entries();while(e.hasMoreElements()){String n=e.nextElement().getName();if(n.startsWith("lib/")){String[] parts=n.split("/");if(parts.length>=3)abis.add(parts[1]);}}}finally{z.close();}
        if(abis.isEmpty())return null;
        for(String a:supported)if(abis.contains(a))return null;
        return "Esta versão do aplicativo não é compatível com o processador deste aparelho ("+(supported.length>0?supported[0]:"?")+"). Ela suporta: "+abis+".";
    }
    private static final String[] SU_PATHS={"/system/xbin/su","/system/bin/su","/sbin/su","/su/bin/su","/system/sbin/su","/vendor/bin/su","/debug_ramdisk/su","/system/su"};
    /** Só verifica se existe o binário su; a autorização é pedida pelo gerenciador de root no momento da instalação. */
    private static boolean suAvailable(){
        for(String p:SU_PATHS)if(new File(p).exists())return true;
        String path=System.getenv("PATH");
        if(path!=null)for(String d:path.split(":"))if(d.length()>0&&new File(d,"su").exists())return true;
        return false;
    }
    private void chooseInstallMethod(final File apk){
        if(!suAvailable()){installWithAndroid(apk);return;}
        new AlertDialog.Builder(this).setTitle("Como instalar o UniTV?").setCancelable(false)
            .setItems(new String[]{"Instalar direto com root (pede autorização)","Usar o instalador do Android"},new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){if(n==0)installWithRoot(apk);else installWithAndroid(apk);}})
            .setNegativeButton("Cancelar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){finishInstall(apk);}}).show();
    }
    private void finishInstall(File apk){deleteTree(apk.getParentFile());installing=false;pendingApk=null;}
    private void installWithRoot(final File apk){
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setMessage("Aguardando a autorização root e instalando o UniTV…");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            String path=apk.getAbsolutePath();
            final boolean safe=path.matches("[A-Za-z0-9_./-]+");
            final RootResult r=safe?runRoot("if [ \"$(id -u)\" != 0 ]; then exit 1; fi; echo LUIZ_ROOT_OK; t=/data/local/tmp/luiz_unitv_$$.apk; rm -f \"$t\"; if cat '"+path+"' > \"$t\" && chmod 644 \"$t\"; then out=$(pm install -r \"$t\" 2>&1); rc=$?; else out=COPY_FAILED; rc=9; fi; rm -f \"$t\"; echo \"$out\"; echo LUIZ_RC:$rc",180000):new RootResult();
            runOnUiThread(new Runnable(){public void run(){
                try{dlg.dismiss();}catch(Exception ignored){}
                if(isFinishing())return;
                boolean root=r.output.contains("LUIZ_ROOT_OK");
                if(root&&r.output.matches("(?s).*(^|\\n)Success\\s.*")){finishInstall(apk);installedDialog();return;}
                if(!root){
                    Toast.makeText(MainActivity.this,"Root indisponível ou não autorizado. Abrindo o instalador do Android…",Toast.LENGTH_LONG).show();
                    installWithAndroid(apk);return;
                }
                String reason=null;for(String line:r.output.split("\\r?\\n"))if(line.contains("INSTALL_FAILED")||line.contains("Failure"))reason=line.trim();
                new AlertDialog.Builder(MainActivity.this).setTitle("A instalação com root falhou").setCancelable(false)
                    .setMessage("O sistema recusou a instalação direta"+(reason!=null?":\n"+reason:".")+"\n\nDeseja tentar com o instalador do Android?")
                    .setPositiveButton("Tentar com o instalador",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){installWithAndroid(apk);}})
                    .setNegativeButton("Cancelar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){finishInstall(apk);}}).show();
            }});
        }}).start();
    }
    private void installWithAndroid(final File apk){
        if(!canInstallUnknown()){
            final String name=installName(apk);pendingApk=apk;leftForPermission=false;
            final String explanation=Build.VERSION.SDK_INT>=26?
                "Ative Permitir desta fonte para o Luiz Launcher e volte.":
                "Ative Fontes desconhecidas em Segurança e volte.";
            new AlertDialog.Builder(this).setTitle("Permissão necessária").setCancelable(false)
                .setMessage("Para instalar "+name+", "+explanation)
                .setPositiveButton("Abrir configuração",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
                    Intent i=Build.VERSION.SDK_INT>=26?new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())):new Intent(Settings.ACTION_SECURITY_SETTINGS);
                    if(!startSafely(i)&&!startSafely(new Intent(Settings.ACTION_SETTINGS))){
                        finishInstall(apk);showMessage("Configuração indisponível",explanation);
                    }
                }})
                .setNegativeButton("Cancelar",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){finishInstall(apk);}}).show();
            return;
        }
        commitSession(apk);
    }
    @Override protected void onPause(){super.onPause();if(pendingApk!=null)leftForPermission=true;}
    private void resumeAfterPermission(){
        if(pendingApk==null||!leftForPermission)return;
        File apk=pendingApk;pendingApk=null;leftForPermission=false;
        if(canInstallUnknown())commitSession(apk);
        else{finishInstall(apk);showMessage("Permissão não concedida","Sem essa permissão o Android não deixa o Luiz Launcher instalar o aplicativo. Tente novamente pela Central de atualizações.");}
    }
    /** Instalador nativo (PackageInstaller): o Android mostra a própria confirmação ao usuário. */
    private void commitSession(final File apk){
        final android.app.ProgressDialog dlg=new android.app.ProgressDialog(this);
        dlg.setMessage("Preparando a instalação…");dlg.setCancelable(false);dlg.show();
        new Thread(new Runnable(){public void run(){
            String error=null;PackageInstaller.Session session=null;
            try{
                PackageInstaller pi=getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(installPackage(apk));params.setSize(apk.length());
                int id=pi.createSession(params);session=pi.openSession(id);
                OutputStream o=session.openWrite(apk.getName(),0,apk.length());InputStream i=new FileInputStream(apk);
                try{byte[] buf=new byte[65536];int r;while((r=i.read(buf))!=-1)o.write(buf,0,r);session.fsync(o);}finally{i.close();o.close();}
                Intent cb=new Intent(MainActivity.this,InstallReceiver.class).setAction(ACTION_INSTALL_STATUS).putExtra("install_package",installPackage(apk));
                int f=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?0x02000000:0); // FLAG_MUTABLE: o sistema preenche o status
                PendingIntent pend=PendingIntent.getBroadcast(MainActivity.this,id,cb,f);
                session.commit(pend.getIntentSender());session.close();session=null;
            }catch(Exception e){
                error="O Android não aceitou iniciar a instalação. Verifique o espaço livre e tente novamente.";
                if(session!=null)try{session.abandon();}catch(Exception ignored){}
            }
            final String err=error;
            runOnUiThread(new Runnable(){public void run(){
                try{dlg.dismiss();}catch(Exception ignored){}
                deleteTree(apk.getParentFile()); // o Android já copiou o APK para a sessão
                installing=false; // daqui em diante a confirmação é do próprio Android
                if(err!=null&&!isFinishing())showMessage("Não foi possível instalar "+installName(apk),err);
            }});
        }}).start();
    }
    private void installedDialog(){
        new AlertDialog.Builder(this).setTitle("UniTV instalado").setMessage("O UniTV foi instalado com sucesso.")
            .setPositiveButton("Abrir UniTV",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){if(!startSafely(launchIntentFor(UNITV_PKG)))Toast.makeText(MainActivity.this,"Não foi possível abrir o UniTV.",Toast.LENGTH_SHORT).show();}})
            .setNegativeButton("Agora não",null).show();
    }
    private void handleInstallResult(Intent i){
        if(i==null||!i.hasExtra("install_status"))return;
        int st=i.getIntExtra("install_status",PackageInstaller.STATUS_FAILURE);
        String detail=i.getStringExtra("install_message");
        i.removeExtra("install_status");installing=false;
        final String pkg=i.getStringExtra("install_package");final boolean launcher=LAUNCHER_PKG.equals(pkg);
        final String name=launcher?"Launcher Luiz":UNITV_PKG.equals(pkg)?"UniTV":(pkg==null?"aplicativo":pkg);
        if(st==PackageInstaller.STATUS_SUCCESS){if(launcher)showMessage("Launcher atualizada","A atualização foi instalada. Seus favoritos e configurações foram preservados.");else if(UNITV_PKG.equals(pkg))installedDialog();else showMessage("Instala\u00e7\u00e3o conclu\u00edda",name+" instalado com sucesso.");return;}
        String msg;
        switch(st){
            case PackageInstaller.STATUS_FAILURE_ABORTED: Toast.makeText(this,"Instalação de "+name+" cancelada.",Toast.LENGTH_SHORT).show();return;
            case PackageInstaller.STATUS_FAILURE_BLOCKED: msg="O Android bloqueou a instalação. Verifique se a instalação de apps desconhecidos está permitida para o Luiz Launcher.";break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: msg="Esta versão do aplicativo não é compatível com este aparelho.";break;
            case PackageInstaller.STATUS_FAILURE_STORAGE: msg="Não há espaço suficiente para instalar o aplicativo.";break;
            case PackageInstaller.STATUS_FAILURE_INVALID: msg="O APK foi recusado pelo Android por ser inválido.";break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT: msg="O Android encontrou um conflito com outra versão já presente no aparelho.";break;
            default: msg="A instalação não foi concluída.";
        }
        if(detail!=null&&detail.length()>0&&detail.length()<300)msg+="\n\nDetalhe do sistema: "+detail;
        showMessage("Não foi possível instalar "+name,msg);
    }
    /** Recebe o resultado do instalador do Android. Só é acionado pelo próprio sistema, sem rodar em segundo plano. */
    public static class InstallReceiver extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            if(i==null||!ACTION_INSTALL_STATUS.equals(i.getAction()))return;
            int st=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            if(st==PackageInstaller.STATUS_PENDING_USER_ACTION){
                Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);
                if(confirm!=null){confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{c.startActivity(confirm);return;}catch(Exception ignored){}}
                st=PackageInstaller.STATUS_FAILURE_BLOCKED;
            }
            Intent m=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("install_status",st).putExtra("install_package",i.getStringExtra("install_package")).putExtra("install_message",i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            try{c.startActivity(m);}catch(Exception ignored){}
        }
    }
}
