package br.luiz.launcher;

import java.util.*;
import java.util.regex.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Catalogo de atualizacoes (apps.json, escrito pelo GitHub Actions) e as regras de comparacao. Java puro, testavel no PC. */
final class Catalogo {
    static final String DONO="luizemsaopaulo", REPO=DONO+"/luiz-launcher", RAMO="main";
    static final String UNITV="com.global.unitviptv", BOX="app.boxconnect.client";
    enum Estado{
        ATUALIZADO("ATUALIZADO"),ATUALIZAR("ATUALIZAR"),INSTALAR("INSTALAR"),SUPERIOR("VERSÃO SUPERIOR INSTALADA"),INCOMPATIVEL("INCOMPATÍVEL"),INDISPONIVEL("INDISPONÍVEL");
        final String rotulo;Estado(String r){rotulo=r;}
    }
    static class App{
        String nome,pacote,cert,url="",versao="",publicado="",sha256="",icone="",iconeSha="",motivo=null;
        long codigo,tamanho;int minSdk,maxSdk;final ArrayList<String> abis=new ArrayList<>();
        boolean disponivel(){return motivo==null;}
    }
    final ArrayList<App> apps=new ArrayList<>();
    final LinkedHashMap<String,Set<String>> fontes=new LinkedHashMap<>();
    int revisao;String gerado="";

    /** Assinaturas oficiais conferidas tambem dentro da Launcher: nem um catalogo alterado consegue troca-las. */
    static String fixada(String pacote){
        if(MainActivity.LAUNCHER_PKG.equals(pacote))return "af36e6928d8bafcd05fec0abdb56b8345f8e2388c10e7459d0a488b7842df690";
        if(UNITV.equals(pacote))return MainActivity.UNITV_CERT;
        if(BOX.equals(pacote))return "ad599b254576b14707745332b4731bc86015eb499bf8a7c8690d9978ae049900";
        return null;
    }
    static boolean urlValida(String url){
        return url!=null&&url.matches("https://github\\.com/"+DONO+"/[A-Za-z0-9_.-]+/releases/(latest/download|download/[A-Za-z0-9_.-]+)/[A-Za-z0-9_.-]+\\.apk");
    }
    static Catalogo ler(String texto) throws Exception{
        if(texto.startsWith("\uFEFF"))texto=texto.substring(1);
        JSONObject raiz=new JSONObject(texto);Catalogo c=new Catalogo();
        c.revisao=raiz.optInt("revision",0);c.gerado=raiz.optString("updatedAt","");
        JSONArray lista=raiz.getJSONArray("catalogo");
        if(lista.length()==0||lista.length()>60)throw new Exception("quantidade de aplicativos");
        Set<String> vistos=new HashSet<>();
        for(int i=0;i<lista.length();i++){
            JSONObject o=lista.getJSONObject(i);App a=new App();
            a.nome=o.optString("name","").trim();a.pacote=o.optString("package","");a.cert=o.optString("certificate_sha256","").toLowerCase(Locale.US);
            if(a.nome.isEmpty()||a.nome.length()>80||a.pacote.length()>200||!a.pacote.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")||!vistos.add(a.pacote))continue;
            c.apps.add(a);
            if(!o.optBoolean("available",false)){a.motivo="Nenhuma versão publicada no momento.";continue;}
            a.url=o.optString("url","");a.versao=o.optString("versionName","");a.codigo=o.optLong("versionCode",0);a.publicado=o.optString("publishedAt","");
            a.tamanho=o.optLong("size",0);a.sha256=o.optString("sha256","").toLowerCase(Locale.US);a.minSdk=o.optInt("minSdk",1);a.maxSdk=o.optInt("maxSdk",0);
            a.icone=o.optString("icon","");a.iconeSha=o.optString("icon_sha256","");
            JSONArray abis=o.optJSONArray("abis");if(abis!=null)for(int j=0;j<abis.length();j++)a.abis.add(abis.getString(j));
            String fixa=fixada(a.pacote);
            if(!a.cert.matches("[0-9a-f]{64}")||(fixa!=null&&!fixa.equals(a.cert)))a.motivo="A assinatura informada no catálogo não é a oficial. Atualização bloqueada.";
            else if(!urlValida(a.url)||!a.sha256.matches("[0-9a-f]{64}")||a.codigo<=0||a.tamanho<1024||a.tamanho>536870912L)a.motivo="Os dados desta versão no catálogo estão incompletos.";
            if(!a.icone.matches("[A-Za-z0-9_./-]+\\.(png|webp)")||a.icone.contains("..")||!a.iconeSha.matches("[0-9a-f]{64}"))a.icone="";
        }
        if(c.apps.isEmpty())throw new Exception("catalogo vazio");
        JSONObject f=raiz.optJSONObject("fontes");
        if(f!=null)for(Iterator<String> it=f.keys();it.hasNext();){
            String repo=it.next();if(!repo.matches(DONO+"/[A-Za-z0-9_.-]+")||c.fontes.size()>=10)continue;
            Set<String> t=new HashSet<>();JSONArray v=f.getJSONArray(repo);for(int j=0;j<v.length();j++)t.add(v.getString(j));
            c.fontes.put(repo,t);
        }
        return c;
    }
    /**
     * Junta o catalogo que outro repositorio autorizado publica de si mesmo (sai na hora da release). So aceita versao
     * maior de um app que ja esta no catalogo principal, com a MESMA assinatura e hospedada naquele repositorio.
     */
    void mesclar(Catalogo o,String repo){
        for(App x:o.apps)for(int i=0;i<apps.size();i++){
            App a=apps.get(i);
            if(!a.pacote.equals(x.pacote)||!a.cert.equals(x.cert)||!x.disponivel()||!x.url.startsWith("https://github.com/"+repo+"/"))continue;
            if(a.disponivel()&&x.codigo<=a.codigo)continue;
            x.nome=a.nome;x.icone=a.icone;x.iconeSha=a.iconeSha;apps.set(i,x);
        }
        Set<String> t=o.fontes.get(repo);if(t!=null&&fontes.containsKey(repo))fontes.get(repo).addAll(t);
    }
    /** instalado<0: nao instalado. Nunca devolve ATUALIZAR para versao igual ou menor (sem downgrade). */
    static Estado estado(App a,long instalado,int sdk,String[] abis){
        if(!a.disponivel())return Estado.INDISPONIVEL;
        if(instalado>a.codigo)return Estado.SUPERIOR;
        if(instalado==a.codigo)return Estado.ATUALIZADO;
        if(incompatibilidade(a,sdk,abis)!=null)return Estado.INCOMPATIVEL;
        return instalado<0?Estado.INSTALAR:Estado.ATUALIZAR;
    }
    static String incompatibilidade(App a,int sdk,String[] abis){
        if(a.minSdk>sdk)return "Precisa do Android "+android(a.minSdk)+" ou mais novo. Este aparelho tem o Android "+android(sdk)+".";
        if(a.maxSdk>0&&a.maxSdk<sdk)return "Esta versão não funciona neste Android, que é mais novo que o permitido.";
        if(a.abis.isEmpty())return null;
        for(String x:abis)if(a.abis.contains(x))return null;
        return "O processador deste aparelho ("+(abis.length>0?abis[0]:"?")+") não é compatível. O aplicativo é para: "+a.abis.toString().replaceAll("[\\[\\]]","")+".";
    }
    static String android(int sdk){
        String[] v={"5.0","5.1","6.0","7.0","7.1","8.0","8.1","9","10","11","12","12L","13","14","15","16"};
        return sdk>=21&&sdk-21<v.length?v[sdk-21]:"(API "+sdk+")";
    }
    static String tamanho(long b){return b<1048576?Math.max(1,Math.round(b/1024.0))+" KB":String.format(Locale.getDefault(),"%.1f MB",b/1048576.0);}

    /** Ramos e tags atuais de um repositorio, direto do servidor Git: sem cache e sem limite de consultas por hora. */
    static String enderecoRefs(String repo){return "https://github.com/"+repo+".git/info/refs?service=git-upload-pack";}
    static String commit(String refs,String ramo){
        Matcher m=Pattern.compile("([0-9a-f]{40}) refs/heads/"+Pattern.quote(ramo)+"\n").matcher(refs);
        return m.find()?m.group(1):null;
    }
    static Set<String> tags(String refs){
        Set<String> t=new TreeSet<>();Matcher m=Pattern.compile("[0-9a-f]{40} refs/tags/([^\n^]+)").matcher(refs);
        while(m.find())t.add(m.group(1));
        return t;
    }
}
