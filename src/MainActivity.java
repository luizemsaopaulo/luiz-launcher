package br.luiz.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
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
    static class App {
        String key, label; ResolveInfo info;
        App(String k,String l,ResolveInfo i){key=k;label=l;info=i;}
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("launcher",MODE_PRIVATE);
        try { JSONArray a=new JSONArray(prefs.getString("favorites","[]")); for(int i=0;i<a.length();i++) favorites.add(a.getString(i)); } catch(Exception ignored){}
        refreshApps();
        if(!prefs.getBoolean("initialized",false)){
            for(App a:apps) if(a.key.startsWith("com.global.unitviptv/") || a.key.startsWith("com.google.android.youtube.tv/")) favorites.add(a.key);
            save(); prefs.edit().putBoolean("initialized",true).apply();
        }
        ready=true;
        render();
    }
    @Override protected void onResume(){super.onResume(); if(ready){rememberFocus(); refreshApps(); render(); startupProtection();}}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i); all=false; refreshApps(); render();}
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
    private void rememberFocus(){View v=getCurrentFocus();if(v!=null && v.getTag() instanceof String)restoreKey=(String)v.getTag();}
    private void render(){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        root=vertical();root.setBackgroundColor(BG);root.setPadding(dp(24),dp(16),dp(24),dp(16));
        root.setClipToPadding(false);
        LinearLayout head=horizontal();
        TextView brand=text(all?"Todos os aplicativos":"Luiz Launcher",32,WHITE,true);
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
        ArrayList<App> visible=new ArrayList<>();
        if(all){ visible.addAll(apps); }else{
            TextView section=text("Meus favoritos",22,ACCENT,true); content.addView(section);
            TextView hint=text("Fixe os apps que usa sempre. Segure OK para editar.",16,MUTED,false);content.addView(hint);
            for(String key:favorites){App a=find(key);if(a!=null)visible.add(a);}
        }
        int count=visible.size()+(all?0:2);
        LinearLayout row=null;
        for(int i=0;i<count;i++){
            if(i%columns==0){row=horizontal();row.setGravity(Gravity.TOP);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(12);content.addView(row,rp);}
            View v=i<visible.size()?tile(visible.get(i)):(i==visible.size()?addTile():cleanTile());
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
    private View tile(final App a){
        LinearLayout box=tileBase(a.key); ImageView img=new ImageView(this);
        try{img.setImageDrawable(a.info.loadIcon(getPackageManager()));}catch(Exception ignored){img.setImageResource(android.R.drawable.sym_def_app_icon);}
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);box.addView(img,new LinearLayout.LayoutParams(dp(64),dp(64)));
        TextView label=text(a.label+(all && favorites.contains(a.key)?"  *":""),18,WHITE,true);label.setGravity(Gravity.CENTER);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);box.addView(label,lp);
        box.setContentDescription(a.label+(favorites.contains(a.key)?", favorito":""));
        box.setOnClickListener(new View.OnClickListener(){public void onClick(View v){restoreKey=a.key;open(a);}});
        box.setOnLongClickListener(new View.OnLongClickListener(){public boolean onLongClick(View v){appMenu(a);return true;}});
        box.setOnKeyListener(new View.OnKeyListener(){public boolean onKey(View v,int k,KeyEvent e){if(k==KeyEvent.KEYCODE_MENU && e.getAction()==KeyEvent.ACTION_UP){appMenu(a);return true;}return false;}});
        return box;
    }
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
        final ArrayList<App> candidates=new ArrayList<>();for(App a:apps)if(!favorites.contains(a.key))candidates.add(a);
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
    private void settings(){
        String[] labels={"Definir como tela inicial","Wi-Fi","Configurações do Android","Sobre o Luiz Launcher","Histórico de limpeza","Proteção do sistema"};
        new AlertDialog.Builder(this).setTitle("Configurações").setItems(labels,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int n){
            if(n==5){protectionMenu();return;}
            if(n==4){cleanHistory();return;}
            if(n==3){new AlertDialog.Builder(MainActivity.this).setTitle("Luiz Launcher 1.3").setMessage("Launcher nativo, sem anúncios, sem rastreamento e sem permissão de internet. Favoritos salvos somente neste aparelho.").setPositiveButton("OK",null).show();return;}
            String action=n==0?Settings.ACTION_HOME_SETTINGS:n==1?Settings.ACTION_WIFI_SETTINGS:Settings.ACTION_SETTINGS;
            try{startActivity(new Intent(action));}catch(Exception e){try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception ignored){Toast.makeText(MainActivity.this,"Configuracao indisponível neste aparelho.",Toast.LENGTH_SHORT).show();}}
        }}).setNegativeButton("Voltar",null).show();
    }
}
