package br.luiz.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Central de atualizacoes (1.8). Consulta o catalogo na hora em que abre, compara versionCode e instala pelo
 * instalador nativo do Android. Nada roda em segundo plano e nada e baixado sem o usuario pedir.
 */
public class AtualizacoesActivity extends Activity {
    private static final int BG=0xff101827,TILE=0xff233247,FOCUS=0xff326d70,ACCENT=0xff8ff1dd,WHITE=0xfff1f5f9,MUTED=0xffaab8cb,ALERTA=0xffffd27d,ERRO=0xffff9b9b;
    private static final String ESPERA="Esperando a sua confirmação na tela do Android…";
    /** Central aberta agora; o InstallReceiver entrega o resultado direto a ela. */
    static AtualizacoesActivity aberta;

    private enum Fase{PARADO,FILA,BAIXANDO,CONFERINDO,PERMISSAO,INSTALANDO}
    private class Item{
        final Catalogo.App app;Catalogo.Estado estado;long instalado=-1;String versaoInstalada="",aviso="";int corAviso=MUTED;Fase fase=Fase.PARADO;Boolean destaque;
        ImageView icone;TextView versoes,detalhe,mensagem,botao;ProgressBar barra;
        Item(Catalogo.App a){app=a;}
    }
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ArrayList<Item> itens=new ArrayList<>();
    private final ArrayDeque<Item> fila=new ArrayDeque<>();
    private SharedPreferences memoria;
    private LinearLayout lista;private TextView situacao,verificar,todos;private ProgressBar girando;
    private int consulta=0;private boolean consultando=false,confiavel=false,visivel=false;
    private Item atual;private File apk;private int sessao=-1;private long prazo;private boolean saiuParaPermissao=false;
    private Download download;
    private int feitos,falhas;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);aberta=this;memoria=getSharedPreferences("atualizacoes",MODE_PRIVATE);
        MainActivity.deleteTree(pasta()); // restos de um download interrompido
        montar();consultar();
    }
    @Override protected void onResume(){
        super.onResume();visivel=true;telaCheia();
        if(atual!=null&&atual.fase==Fase.PERMISSAO&&saiuParaPermissao){
            saiuParaPermissao=false;
            if(podeInstalar())instalar();else terminar("Sem a permissão, o Android não deixa a Launcher instalar aplicativos.",ERRO);
        }
        atualizarInstalados();
        if(atual!=null&&atual.fase==Fase.INSTALANDO)vigiar();
    }
    @Override protected void onPause(){super.onPause();visivel=false;if(atual!=null&&atual.fase==Fase.PERMISSAO)saiuParaPermissao=true;}
    @Override protected void onDestroy(){
        super.onDestroy();if(aberta==this)aberta=null;
        ui.removeCallbacksAndMessages(null);consulta++;pararDownload();
        if(atual==null||atual.fase!=Fase.BAIXANDO&&atual.fase!=Fase.CONFERINDO)MainActivity.deleteTree(pasta());
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);montar();mostrarLista();pintar();}
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)telaCheia();}
    @Override public void onBackPressed(){
        if(atual==null&&fila.isEmpty()){super.onBackPressed();return;}
        new AlertDialog.Builder(this).setTitle("Sair das atualizações?").setMessage("O que ainda não foi instalado será cancelado. Nenhum aplicativo perde dados.")
            .setPositiveButton("Sair",(d,n)->{fila.clear();pararDownload();finish();}).setNegativeButton("Continuar aqui",null).show();
    }
    private void telaCheia(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);}
    private File pasta(){return new File(getCacheDir(),"atualizacoes");}

    // ---------------------------------------------------------------- tela
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable fundo(int cor,int borda){GradientDrawable d=new GradientDrawable();d.setColor(cor);d.setCornerRadius(dp(12));if(borda!=0)d.setStroke(dp(3),borda);return d;}
    private StateListDrawable seletor(int cor){StateListDrawable d=new StateListDrawable();d.addState(new int[]{android.R.attr.state_focused},fundo(FOCUS,ACCENT));d.addState(new int[]{android.R.attr.state_pressed},fundo(FOCUS,WHITE));d.addState(new int[]{},fundo(cor,0));return d;}
    private TextView texto(String s,int tam,int cor,boolean negrito){TextView t=new TextView(this);t.setText(s);t.setTextSize(tam);t.setTextColor(cor);if(negrito)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private LinearLayout caixa(int o){LinearLayout l=new LinearLayout(this);l.setOrientation(o);if(o==LinearLayout.HORIZONTAL)l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView botao(String s,String marca,Runnable acao){
        TextView v=texto(s,15,WHITE,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(8),0,dp(8),0);v.setMaxLines(2);v.setBackground(seletor(TILE));
        v.setFocusable(true);v.setClickable(true);v.setTag(marca);v.setOnClickListener(x->acao.run());return v;
    }
    private static void escrever(TextView v,CharSequence s){if(!TextUtils.equals(v.getText(),s))v.setText(s);} // evita relayout em box fraca
    private void montar(){
        View f=getCurrentFocus();Object marca=f==null?null:f.getTag();
        LinearLayout raiz=caixa(LinearLayout.VERTICAL);raiz.setBackgroundColor(BG);raiz.setPadding(dp(24),dp(16),dp(24),dp(12));
        LinearLayout topo=caixa(LinearLayout.HORIZONTAL);
        topo.addView(texto("Atualizações",30,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
        verificar=botao("Verificar novamente","verificar",this::consultar);
        todos=botao("Atualizar todos","todos",this::atualizarTodos);
        TextView permissao=botao("Permissão","permissao",this::mostrarPermissao);
        int[] larg={158,150,108};TextView[] bs={verificar,todos,permissao};
        for(int i=0;i<3;i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(larg[i]),dp(46));p.leftMargin=dp(10);topo.addView(bs[i],p);}
        raiz.addView(topo);
        LinearLayout linha=caixa(LinearLayout.HORIZONTAL);
        girando=new ProgressBar(this);girando.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(20),dp(20));gp.rightMargin=dp(10);linha.addView(girando,gp);
        String antes=situacao==null?"":situacao.getText().toString();int cor=situacao==null?MUTED:situacao.getCurrentTextColor();
        situacao=texto(antes,16,cor,false);linha.addView(situacao,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);linha.setMinimumHeight(dp(26));raiz.addView(linha,lp);
        ScrollView rolagem=new ScrollView(this);rolagem.setPadding(0,dp(4),0,0);
        lista=caixa(LinearLayout.VERTICAL);rolagem.addView(lista,new ScrollView.LayoutParams(-1,-2));
        raiz.addView(rolagem,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(raiz);girando.setVisibility(consultando?View.VISIBLE:View.GONE);
        View alvo=marca==null?null:raiz.findViewWithTag(marca);(alvo!=null?alvo:verificar).requestFocus();
    }
    private void dizer(String s,int cor){situacao.setTextColor(cor);escrever(situacao,s);}
    private void mostrarLista(){
        View f=getCurrentFocus();Object marca=f==null?null:f.getTag();
        lista.removeAllViews();for(Item i:itens)lista.addView(linha(i),margem());
        View alvo=marca==null?null:lista.findViewWithTag(marca);if(alvo!=null)alvo.requestFocus();
        pintar();carregarIcones();
    }
    private LinearLayout.LayoutParams margem(){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(8);return p;}
    private View linha(final Item i){
        LinearLayout v=caixa(LinearLayout.HORIZONTAL);v.setBackground(fundo(0xff1a2638,0));v.setPadding(dp(14),dp(10),dp(14),dp(10));
        i.icone=new ImageView(this);i.icone.setScaleType(ImageView.ScaleType.FIT_CENTER);v.addView(i.icone,new LinearLayout.LayoutParams(dp(56),dp(56)));
        LinearLayout meio=caixa(LinearLayout.VERTICAL);
        TextView nome=texto(i.app.nome,20,WHITE,true);nome.setMaxLines(1);nome.setEllipsize(TextUtils.TruncateAt.END);meio.addView(nome);
        i.versoes=texto("",15,WHITE,false);meio.addView(i.versoes);
        i.detalhe=texto("",13,MUTED,false);meio.addView(i.detalhe);
        i.barra=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);i.barra.setMax(1000);
        i.barra.setProgressTintList(ColorStateList.valueOf(ACCENT));i.barra.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(14));bp.topMargin=dp(3);meio.addView(i.barra,bp);
        i.mensagem=texto("",14,MUTED,false);i.mensagem.setMaxLines(3);meio.addView(i.mensagem);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,-2,1);mp.leftMargin=dp(16);mp.rightMargin=dp(16);v.addView(meio,mp);
        i.destaque=null;i.botao=botao("","app:"+i.app.pacote,()->tocar(i));i.botao.setTextSize(14);
        // Pelo controle, mostra a linha inteira (com a mensagem), nao so o botao.
        i.botao.setOnFocusChangeListener((x,f)->{if(f)mostrarInteira(v);});
        v.addView(i.botao,new LinearLayout.LayoutParams(dp(164),dp(50)));
        return v;
    }
    private void mostrarInteira(final View linha){linha.post(()->linha.requestRectangleOnScreen(new android.graphics.Rect(0,0,linha.getWidth(),linha.getHeight()),false));}
    private void pintar(){
        int n=0;for(Item i:itens){pintar(i);if(confiavel&&i.fase==Fase.PARADO&&i.estado==Catalogo.Estado.ATUALIZAR)n++;}
        escrever(todos,n>0?"Atualizar todos ("+n+")":"Atualizar todos");todos.setAlpha(n>0?1f:.55f);
        verificar.setAlpha(consultando?.55f:1f);
    }
    private void pintar(Item i){
        if(i.botao==null)return;
        escrever(i.versoes,"Instalada: "+(i.instalado<0?"não instalado":i.versaoInstalada)+"   •   Disponível: "+(!confiavel?"não verificada":i.app.disponivel()?i.app.versao:"nenhuma"));
        String d=confiavel&&i.app.disponivel()?"Publicada em "+data(i.app.publicado)+"   •   "+Catalogo.tamanho(i.app.tamanho):"";
        escrever(i.detalhe,d);i.detalhe.setVisibility(d.isEmpty()?View.GONE:View.VISIBLE);
        boolean ocupado=i.fase!=Fase.PARADO&&i.fase!=Fase.FILA;
        i.barra.setVisibility(ocupado?View.VISIBLE:View.GONE);
        if(i.fase!=Fase.BAIXANDO)i.barra.setIndeterminate(ocupado);
        String m=i.aviso;int cor=i.corAviso;
        if(m.isEmpty()&&confiavel){
            if(!i.app.disponivel())m=i.app.motivo;
            else if(assinaturaTrocada(i))m="O aplicativo instalado tem outra assinatura digital. Por segurança, não será substituído.";
            else if(i.estado==Catalogo.Estado.INCOMPATIVEL)m=Catalogo.incompatibilidade(i.app,Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS);
            cor=ALERTA;
        }
        escrever(i.mensagem,m==null?"":m);i.mensagem.setTextColor(cor);int vis=TextUtils.isEmpty(m)?View.GONE:View.VISIBLE;
        if(i.mensagem.getVisibility()!=vis){i.mensagem.setVisibility(vis);if(i.botao.isFocused())mostrarInteira((View)i.botao.getParent());}
        String r;boolean acao=false;
        switch(i.fase){
            case FILA:r="NA FILA";break;
            case BAIXANDO:r="CANCELAR";acao=true;break;
            case CONFERINDO:r="CONFERINDO…";break;
            case PERMISSAO:case INSTALANDO:r="INSTALANDO…";break;
            default:r=i.estado.rotulo;acao=i.estado==Catalogo.Estado.ATUALIZAR||i.estado==Catalogo.Estado.INSTALAR;
        }
        escrever(i.botao,r);i.botao.setTextColor(acao?WHITE:i.estado==Catalogo.Estado.ATUALIZADO?ACCENT:i.estado==Catalogo.Estado.INCOMPATIVEL?ALERTA:MUTED);
        if(i.destaque==null||i.destaque!=acao){i.destaque=acao;i.botao.setBackground(seletor(acao?0xff2b6f6a:TILE));}
        i.botao.setContentDescription(i.app.nome+", "+r);
    }
    private String data(String iso){
        try{SimpleDateFormat e=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US);e.setTimeZone(TimeZone.getTimeZone("UTC"));return new SimpleDateFormat("dd/MM/yyyy",Locale.US).format(e.parse(iso));}catch(Exception x){return "data desconhecida";}
    }

    // ---------------------------------------------------------------- consulta ao catalogo
    private void consultar(){
        if(consultando)return;
        if(atual!=null||!fila.isEmpty()){Toast.makeText(this,"Espere a atualização em andamento terminar.",Toast.LENGTH_SHORT).show();return;}
        consultando=true;confiavel=false;final int vez=++consulta;
        girando.setVisibility(View.VISIBLE);dizer("Consultando as versões publicadas no GitHub…",MUTED);
        for(Item i:itens)i.aviso="";
        pintar();
        new Thread(()->{
            String corpo=null,commit=null,refs=null;boolean atrasado=false;GitHubHttp.Falha falha=null;Catalogo c=null;
            // 1) commit atual do repositorio (sem cache) e o apps.json exatamente desse commit
            try{
                refs=utf(GitHubHttp.ler(Catalogo.enderecoRefs(Catalogo.REPO),null,524288));commit=Catalogo.commit(refs,Catalogo.RAMO);
                if(commit!=null)corpo=utf(GitHubHttp.ler("https://raw.githubusercontent.com/"+Catalogo.REPO+"/"+commit+"/apps.json",null,262144));
            }catch(GitHubHttp.Falha e){falha=e;}
            // 2) API do GitHub; 3) endereco publico, que o GitHub guarda em cache por ate 5 minutos
            if(corpo==null)try{corpo=utf(GitHubHttp.ler("https://api.github.com/repos/"+Catalogo.REPO+"/contents/apps.json?ref="+Catalogo.RAMO,"application/vnd.github.raw+json",262144));commit=null;}catch(GitHubHttp.Falha e){if(falha==null)falha=e;}
            if(corpo==null)try{corpo=utf(GitHubHttp.ler("https://raw.githubusercontent.com/"+Catalogo.REPO+"/"+Catalogo.RAMO+"/apps.json",null,262144));commit=null;atrasado=true;}catch(GitHubHttp.Falha e){if(falha==null)falha=e;}
            if(corpo!=null)try{c=Catalogo.ler(corpo);}catch(Exception e){falha=new GitHubHttp.Falha("O catálogo publicado está com erro.",false);}
            // 4) publicacoes mais novas que o catalogo principal: cada repositorio autorizado publica o proprio apps.json
            final ArrayList<String> novas=new ArrayList<>();boolean parcial=false;
            if(c!=null)for(String repo:new ArrayList<>(c.fontes.keySet()))try{
                boolean principal=repo.equals(Catalogo.REPO);
                String r=principal&&refs!=null?refs:utf(GitHubHttp.ler(Catalogo.enderecoRefs(repo),null,524288));
                Set<String> t=Catalogo.tags(r);t.removeAll(c.fontes.get(repo));
                String cr=Catalogo.commit(r,"main");
                if(!t.isEmpty()&&!principal&&cr!=null)try{c.mesclar(Catalogo.ler(utf(GitHubHttp.ler("https://raw.githubusercontent.com/"+repo+"/"+cr+"/apps.json",null,262144))),repo);t.removeAll(c.fontes.get(repo));}catch(Exception ignored){}
                novas.addAll(t);
            }catch(GitHubHttp.Falha e){parcial=true;}
            final Catalogo cat=c;final GitHubHttp.Falha f=falha;final String texto=corpo,cm=commit;
            final String extra=(atrasado?" Consulta por rota alternativa: uma publicação dos últimos 5 minutos pode não aparecer.":"")+(parcial?" Uma das fontes não respondeu; verifique novamente mais tarde.":"");
            ui.post(()->{if(vez==consulta&&!isFinishing())receber(cat,texto,cm,f,extra,novas);});
        }).start();
    }
    private static String utf(byte[] b){try{return new String(b,"UTF-8");}catch(Exception e){return "";}}
    private String commitIcones=null;
    private void receber(Catalogo c,String texto,String commit,GitHubHttp.Falha f,String extra,List<String> novas){
        consultando=false;girando.setVisibility(View.GONE);
        if(c==null){
            // Sem resposta: mostra so o que esta instalado, sem afirmar nada sobre versoes novas.
            if(itens.isEmpty())try{trocar(Catalogo.ler(memoria.getString("ultimo","")));}catch(Exception e){trocar(basico());}
            confiavel=false;for(Item i:itens)i.estado=Catalogo.Estado.INDISPONIVEL;
            dizer("Não foi possível verificar as atualizações. "+(f==null?"":f.getMessage()),ERRO);
            mostrarLista();return;
        }
        memoria.edit().putString("ultimo",texto).apply();
        commitIcones=commit==null?Catalogo.RAMO:commit;confiavel=true;trocar(c);
        if(!fila.isEmpty()||atual!=null)return;
        resumo(extra);
        // Publicacao tao recente que o GitHub ainda nao conferiu: avisa em vez de dizer que esta tudo em dia.
        if(!novas.isEmpty())dizer("Publicação nova ("+TextUtils.join(", ",novas)+") ainda sendo conferida pelo GitHub. Toque em Verificar novamente daqui a alguns minutos.",ALERTA);
        mostrarLista();
        if(consulta==1&&todos.getAlpha()==1f)todos.requestFocus();
    }
    private void trocar(Catalogo c){itens.clear();for(Catalogo.App a:c.apps)itens.add(new Item(a));lerInstalados();}
    private static Catalogo basico(){
        Catalogo c=new Catalogo();String[][] v={{"Luiz Launcher",MainActivity.LAUNCHER_PKG},{"UniTV",Catalogo.UNITV},{"Box Connect AI",Catalogo.BOX}};
        for(String[] x:v){Catalogo.App a=new Catalogo.App();a.nome=x[0];a.pacote=x[1];a.cert=Catalogo.fixada(x[1]);a.motivo="";c.apps.add(a);}
        return c;
    }
    private void resumo(String extra){
        int n=0,novos=0;for(Item i:itens){if(i.estado==Catalogo.Estado.ATUALIZAR)n++;if(i.estado==Catalogo.Estado.INSTALAR)novos++;}
        String s=n==0?"Tudo em dia.":n==1?"1 atualização disponível.":n+" atualizações disponíveis.";
        if(novos>0)s+=" "+(novos==1?"1 aplicativo pode ser instalado.":novos+" aplicativos podem ser instalados.");
        dizer(s+" Verificado às "+new SimpleDateFormat("HH:mm",Locale.US).format(new Date())+"."+extra,n>0?ALERTA:ACCENT);
    }

    // ---------------------------------------------------------------- aplicativos instalados
    @SuppressWarnings("deprecation") private int marcas(){return PackageManager.GET_SIGNATURES|(Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:0);}
    @SuppressWarnings("deprecation") private static long codigo(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private final HashMap<String,Set<String>> assinaturas=new HashMap<>();
    private void lerInstalados(){for(Item i:itens)lerInstalado(i);}
    private void lerInstalado(Item i){
        assinaturas.remove(i.app.pacote);
        try{PackageInfo p=getPackageManager().getPackageInfo(i.app.pacote,marcas());i.instalado=codigo(p);i.versaoInstalada=p.versionName==null?String.valueOf(i.instalado):p.versionName;assinaturas.put(i.app.pacote,MainActivity.signerHashes(p));}
        catch(Exception e){i.instalado=-1;i.versaoInstalada="";}
        i.estado=confiavel?Catalogo.estado(i.app,i.instalado,Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS):Catalogo.Estado.INDISPONIVEL;
        if(i.estado==Catalogo.Estado.ATUALIZAR&&assinaturaTrocada(i))i.estado=Catalogo.Estado.INCOMPATIVEL;
    }
    private boolean assinaturaTrocada(Item i){Set<String> s=assinaturas.get(i.app.pacote);return i.instalado>=0&&i.app.disponivel()&&s!=null&&!s.equals(Collections.singleton(i.app.cert));}
    private void atualizarInstalados(){if(itens.isEmpty()||consultando)return;lerInstalados();pintar();}

    // ---------------------------------------------------------------- icones
    private void carregarIcones(){
        final ArrayList<Item> faltam=new ArrayList<>();
        for(Item i:itens){
            Drawable d=null;
            if(i.instalado>=0)try{d=getPackageManager().getApplicationIcon(i.app.pacote);}catch(Exception ignored){}
            if(d==null&&Catalogo.UNITV.equals(i.app.pacote))d=recurso("unitv");
            if(d==null){Bitmap b=guardado(i.app);if(b!=null)d=new BitmapDrawable(getResources(),b);else if(!i.app.icone.isEmpty())faltam.add(i);}
            if(d==null)d=getResources().getDrawable(android.R.drawable.sym_def_app_icon);
            i.icone.setImageDrawable(d);
        }
        if(faltam.isEmpty()||!confiavel)return;
        final String ref=commitIcones;final int vez=consulta;
        new Thread(()->{for(final Item i:faltam)try{
            byte[] b=GitHubHttp.ler("https://raw.githubusercontent.com/"+Catalogo.REPO+"/"+ref+"/"+i.app.icone,null,262144);
            if(!i.app.iconeSha.equals(MainActivity.sha256(b)))continue;
            File f=arquivoIcone(i.app);f.getParentFile().mkdirs();
            try(FileOutputStream o=new FileOutputStream(f)){o.write(b);}
            final Bitmap m=guardado(i.app);
            if(m!=null)ui.post(()->{if(vez==consulta&&!isFinishing())i.icone.setImageBitmap(m);});
        }catch(Exception ignored){}}).start();
    }
    private Drawable recurso(String n){int id=getResources().getIdentifier(n,"drawable",getPackageName());return id==0?null:getResources().getDrawable(id);}
    private File arquivoIcone(Catalogo.App a){return new File(new File(getCacheDir(),"icones"),a.iconeSha+".img");}
    private Bitmap guardado(Catalogo.App a){
        if(a.icone.isEmpty())return null;String p=arquivoIcone(a).getPath();
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(p,o);
        if(o.outWidth<=0||o.outWidth>512||o.outHeight>512)return null;
        return BitmapFactory.decodeFile(p);
    }

    // ---------------------------------------------------------------- acoes
    private void tocar(final Item i){
        if(i.fase==Fase.BAIXANDO){pararDownload();terminar("Download cancelado.",MUTED);return;}
        if(i.fase==Fase.FILA){fila.remove(i);i.fase=Fase.PARADO;pintar();return;}
        if(i.fase!=Fase.PARADO)return;
        if(confiavel&&!consultando&&(i.estado==Catalogo.Estado.ATUALIZAR||i.estado==Catalogo.Estado.INSTALAR)){feitosZerar();enfileirar(i);seguir();return;}
        String m;
        if(consultando)m="Espere a consulta terminar.";
        else if(!confiavel)m="Não foi possível consultar o GitHub. Verifique a internet e toque em Verificar novamente.";
        else if(i.estado==Catalogo.Estado.SUPERIOR)m="A versão instalada ("+i.versaoInstalada+") é mais nova que a publicada ("+i.app.versao+"). A Launcher nunca troca por uma versão mais antiga.";
        else if(i.estado==Catalogo.Estado.ATUALIZADO)m="Versão "+i.versaoInstalada+" instalada, igual à publicada em "+data(i.app.publicado)+".";
        else m=i.mensagem.getText().toString();
        String tecnico=i.app.disponivel()&&confiavel?"\n\nPacote: "+i.app.pacote+"\nCódigo da versão: instalado "+(i.instalado<0?"-":i.instalado)+", publicado "+i.app.codigo+"\nAndroid mínimo: "+Catalogo.android(i.app.minSdk)+"\nSHA-256: "+i.app.sha256:"";
        new AlertDialog.Builder(this).setTitle(i.app.nome+" • "+i.estado.rotulo).setMessage(m+tecnico).setPositiveButton("OK",null).show();
    }
    private void feitosZerar(){if(atual==null&&fila.isEmpty()){feitos=0;falhas=0;}}
    private void enfileirar(Item i){i.aviso="";i.fase=Fase.FILA;fila.add(i);}
    private void atualizarTodos(){
        if(consultando){Toast.makeText(this,"Espere a consulta terminar.",Toast.LENGTH_SHORT).show();return;}
        if(!confiavel){Toast.makeText(this,"As versões não foram verificadas. Toque em Verificar novamente.",Toast.LENGTH_SHORT).show();return;}
        feitosZerar();Item propria=null;int n=0;
        for(Item i:itens)if(i.fase==Fase.PARADO&&i.estado==Catalogo.Estado.ATUALIZAR){n++;if(MainActivity.LAUNCHER_PKG.equals(i.app.pacote))propria=i;else enfileirar(i);}
        if(propria!=null)enfileirar(propria); // por ultimo: o Android fecha a Launcher ao atualiza-la
        if(n==0)Toast.makeText(this,"Nenhuma atualização pendente.",Toast.LENGTH_SHORT).show();
        seguir();
    }
    private void seguir(){
        if(atual!=null){pintar();return;}
        atual=fila.poll();
        if(atual==null){
            if(feitos+falhas>0){String s=feitos==0?"":feitos==1?"1 aplicativo instalado com sucesso.":feitos+" aplicativos instalados com sucesso.";if(falhas>0)s+=(s.isEmpty()?"":" ")+(falhas==1?"1 não foi concluído.":falhas+" não foram concluídos.");dizer(s,falhas>0?ERRO:ACCENT);}
            pintar();return;
        }
        atual.fase=Fase.BAIXANDO;atual.aviso="Conectando ao GitHub…";atual.corAviso=MUTED;atual.barra.setIndeterminate(true);
        dizer("Atualizando "+atual.app.nome+"…",MUTED);pintar();baixar(atual);
    }
    private void pararDownload(){
        final Download d=download;download=null;if(d==null)return;
        d.cancelado=true;final HttpURLConnection c=d.conexao;
        if(c!=null)new Thread(()->{try{c.disconnect();}catch(Exception ignored){}}).start(); // libera a rede sem travar a tela
    }
    private static class Download{volatile boolean cancelado;volatile HttpURLConnection conexao;}
    private void baixar(final Item i){
        final Download d=download=new Download();MainActivity.deleteTree(pasta());
        final File dir=new File(pasta(),String.valueOf(SystemClock.elapsedRealtime()));dir.mkdirs();
        final File parte=new File(dir,"app.apk.part"),pronto=new File(dir,"app.apk");
        new Thread(()->{
            String erro=null;
            try{
                MainActivity.fetch(i.app.url,parte,new MainActivity.Fetch(){
                    public boolean canceled(){return d.cancelado;}
                    public void connection(HttpURLConnection c){d.conexao=c;if(d.cancelado)try{c.disconnect();}catch(Exception ignored){}}
                    public void progress(final long f,final long t){ui.post(()->{if(d.cancelado||i.fase!=Fase.BAIXANDO)return;long total=t>0?t:i.app.tamanho;i.barra.setIndeterminate(false);i.barra.setProgress((int)Math.min(1000,f*1000/total));i.aviso="Baixando "+Math.min(100,f*100/total)+"%   ("+Catalogo.tamanho(f)+" de "+Catalogo.tamanho(total)+")";escrever(i.mensagem,i.aviso);});}
                    public long freeSpace(){return dir.getUsableSpace();}
                });
            }catch(MainActivity.FetchError e){erro=e.getMessage();}
            finally{d.conexao=null;}
            if(!d.cancelado&&erro==null){
                ui.post(()->{if(d.cancelado)return;i.fase=Fase.CONFERINDO;i.aviso="Conferindo integridade e assinatura…";pintar(i);});
                erro=parte.renameTo(pronto)?conferir(pronto,i.app):"Não foi possível salvar o arquivo baixado.";
            }
            final String e=erro;
            if(d.cancelado||e!=null)MainActivity.deleteTree(dir);
            ui.post(()->{
                if(d.cancelado||isFinishing()||atual!=i)return;
                download=null;
                if(e!=null)terminar(e,ERRO);
                else{apk=pronto;pedirInstalacao();}
            });
        }).start();
    }
    /** Tudo precisa bater com o catalogo e com o que esta instalado. Devolve null se estiver tudo certo. */
    private String conferir(File f,Catalogo.App a){
        try{
            if(f.length()!=a.tamanho||!a.sha256.equals(sha(f)))return "O arquivo baixado é diferente do publicado (SHA-256 não confere). Nada foi instalado.";
            PackageManager pm=getPackageManager();PackageInfo p=pm.getPackageArchiveInfo(f.getAbsolutePath(),marcas());
            if(p==null)return "O arquivo baixado não é um aplicativo Android válido. Nada foi instalado.";
            if(!a.pacote.equals(p.packageName))return "O arquivo baixado é de outro aplicativo ("+p.packageName+"). Nada foi instalado.";
            Set<String> oficial=Collections.singleton(a.cert);
            if(!oficial.equals(MainActivity.signerHashes(p)))return "A assinatura digital do arquivo não é a oficial. Por segurança, nada foi instalado.";
            if(codigo(p)!=a.codigo)return "A versão do arquivo é diferente da anunciada. Nada foi instalado.";
            try{
                PackageInfo ja=pm.getPackageInfo(a.pacote,marcas());
                if(!oficial.equals(MainActivity.signerHashes(ja)))return "O aplicativo instalado tem outra assinatura digital. Por segurança, não será substituído.";
                if(codigo(p)<=codigo(ja))return "A versão instalada já é igual ou mais nova. Nada foi alterado.";
            }catch(PackageManager.NameNotFoundException ignored){}
            if(Build.VERSION.SDK_INT>=24&&p.applicationInfo!=null&&p.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)return "Esta versão precisa de um Android mais novo. Nada foi instalado.";
            return MainActivity.abiProblem(f,Build.SUPPORTED_ABIS);
        }catch(Exception e){return "Não foi possível conferir o arquivo baixado. Nada foi instalado.";}
    }
    static String sha(File f) throws Exception{
        java.security.MessageDigest d=java.security.MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];int r;
        try(InputStream in=new FileInputStream(f)){while((r=in.read(b))!=-1)d.update(b,0,r);}
        StringBuilder s=new StringBuilder();for(byte x:d.digest())s.append(String.format(Locale.US,"%02x",x&0xff));return s.toString();
    }
    private void terminar(String aviso,int cor){
        Item i=atual;if(i==null)return;
        MainActivity.deleteTree(pasta());apk=null;sessao=-1;ui.removeCallbacks(vigia);
        i.fase=Fase.PARADO;i.aviso=aviso;i.corAviso=cor;atual=null;lerInstalado(i);
        if(cor==ACCENT)feitos++;else falhas++;
        seguir();
    }

    // ---------------------------------------------------------------- instalacao pelo Android
    @SuppressWarnings("deprecation") private boolean podeInstalar(){
        try{return Build.VERSION.SDK_INT>=26?getPackageManager().canRequestPackageInstalls():Settings.Secure.getInt(getContentResolver(),Settings.Secure.INSTALL_NON_MARKET_APPS,0)==1;}catch(Exception e){return false;}
    }
    private boolean abrirPermissao(){
        Intent[] v={Build.VERSION.SDK_INT>=26?new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())):new Intent(Settings.ACTION_SECURITY_SETTINGS),new Intent(Settings.ACTION_SETTINGS)};
        for(Intent i:v)try{startActivity(i);return true;}catch(Exception ignored){}
        return false;
    }
    private String comoPermitir(){return Build.VERSION.SDK_INT>=26?"Ative Permitir desta fonte para o Luiz Launcher e volte.":"Ative Fontes desconhecidas em Segurança e volte.";}
    private void mostrarPermissao(){
        if(podeInstalar()){new AlertDialog.Builder(this).setTitle("Permissão concedida").setMessage("O Android permite instalar aplicativos pela Launcher Luiz.").setPositiveButton("OK",null).show();return;}
        new AlertDialog.Builder(this).setTitle("Permitir instalação de atualizações").setMessage(comoPermitir()+" Nada é baixado nem instalado sem você pedir.")
            .setPositiveButton("Abrir configuração",(d,n)->{if(!abrirPermissao())Toast.makeText(this,"Este aparelho não tem a tela de permissão.",Toast.LENGTH_LONG).show();}).setNegativeButton("Agora não",null).show();
    }
    private void pedirInstalacao(){
        if(podeInstalar()){instalar();return;}
        atual.fase=Fase.PERMISSAO;atual.aviso="Falta permitir a instalação no Android.";pintar();
        new AlertDialog.Builder(this).setTitle("Permissão necessária").setCancelable(false).setMessage("Para instalar "+atual.app.nome+": "+comoPermitir())
            .setPositiveButton("Abrir configuração",(d,n)->{if(!abrirPermissao())terminar("Este aparelho não tem a tela de permissão de instalação.",ERRO);})
            .setNegativeButton("Cancelar",(d,n)->terminar("Instalação cancelada.",MUTED)).show();
    }
    private void instalar(){
        final Item i=atual;final File f=apk;i.fase=Fase.INSTALANDO;i.aviso="Preparando a instalação…";i.corAviso=MUTED;pintar();
        new Thread(()->{
            boolean ok=false;PackageInstaller.Session s=null;int id=-1;
            try{
                PackageInstaller pi=getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(i.app.pacote);p.setSize(f.length());
                id=pi.createSession(p);s=pi.openSession(id);
                OutputStream o=s.openWrite("app.apk",0,f.length());InputStream in=new FileInputStream(f);
                try{byte[] b=new byte[65536];int r;while((r=in.read(b))!=-1)o.write(b,0,r);s.fsync(o);}finally{in.close();o.close();}
                final int sid=id;ui.post(()->{if(atual==i){sessao=sid;i.aviso=ESPERA;pintar(i);prazo=SystemClock.elapsedRealtime()+300000;vigiar();}});
                Intent cb=new Intent(this,MainActivity.InstallReceiver.class).setAction(MainActivity.ACTION_INSTALL_STATUS).putExtra("install_package",i.app.pacote).putExtra("central_sessao",id);
                PendingIntent pend=PendingIntent.getBroadcast(this,id,cb,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
                s.commit(pend.getIntentSender());ok=true;
            }catch(Exception e){if(s!=null)try{s.abandon();}catch(Exception ignored){}}
            finally{if(s!=null)try{s.close();}catch(Exception ignored){}}
            MainActivity.deleteTree(f.getParentFile()); // o Android ja copiou o APK
            if(!ok)ui.post(()->{if(atual==i)terminar("O Android não aceitou iniciar a instalação. Verifique o espaço livre e tente de novo.",ERRO);});
        }).start();
    }
    /** Chamado pelo InstallReceiver. true = tratado aqui. */
    boolean resultado(int st,int sid,String detalhe,Intent confirmar){
        if(isFinishing()||atual==null||atual.fase!=Fase.INSTALANDO||(sessao!=-1&&sid!=sessao))return false;
        if(st==PackageInstaller.STATUS_PENDING_USER_ACTION){
            if(confirmar!=null)try{startActivity(confirmar);return true;}catch(Exception ignored){}
            terminar("O Android não abriu a tela de confirmação.",ERRO);return true;
        }
        if(st==PackageInstaller.STATUS_SUCCESS){concluir();return true;}
        String m;
        switch(st){
            case PackageInstaller.STATUS_FAILURE_ABORTED:terminar("Instalação cancelada.",MUTED);return true;
            case PackageInstaller.STATUS_FAILURE_BLOCKED:m="O Android bloqueou a instalação.";break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:m="O Android informou que esta versão não é compatível com o aparelho.";break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:m="Não há espaço suficiente no aparelho.";break;
            case PackageInstaller.STATUS_FAILURE_INVALID:m="O Android recusou o arquivo por ser inválido.";break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:m="O Android encontrou conflito com a versão já instalada. Nada foi alterado.";break;
            default:m="A instalação não foi concluída.";
        }
        terminar(m+(detalhe!=null&&!detalhe.isEmpty()&&detalhe.length()<160?" ("+detalhe+")":""),ERRO);return true;
    }
    private void concluir(){
        Item i=atual;lerInstalado(i);
        if(i.instalado>=i.app.codigo)terminar("Versão "+i.versaoInstalada+" instalada com sucesso.",ACCENT);
        else terminar("O Android não confirmou a versão nova.",ERRO);
    }
    /** Firmwares que nao devolvem o resultado: confere direto o que esta instalado e se a sessao ainda existe. */
    private int semSessao=0;
    private final Runnable vigia=new Runnable(){public void run(){
        if(atual==null||atual.fase!=Fase.INSTALANDO||sessao<0||!visivel)return;
        lerInstalado(atual);
        if(atual.instalado>=atual.app.codigo){concluir();return;}
        PackageInstaller pi=getPackageManager().getPackageInstaller();
        if(pi.getSessionInfo(sessao)==null){if(++semSessao>=4){terminar("A instalação não foi concluída.",ERRO);return;}}
        else{semSessao=0;if(SystemClock.elapsedRealtime()>prazo){try{pi.abandonSession(sessao);}catch(Exception ignored){}terminar("A instalação não foi confirmada a tempo.",ERRO);return;}}
        ui.postDelayed(this,2000);
    }};
    private void vigiar(){semSessao=0;ui.removeCallbacks(vigia);ui.postDelayed(vigia,2000);}
}
