package br.luiz.launcher;

import java.io.File;
import java.net.HttpURLConnection;
import java.security.cert.Certificate;
import java.util.*;
import java.util.jar.*;

/** Testes de JVM das partes Java puras do Luiz Launcher (rodam no PC, com android.jar só para carregar a classe). */
public class TestesLauncher {
    static int ok=0, falhas=0;
    static void check(String nome, boolean cond, String info){ if(cond){ok++;System.out.println("OK    "+nome);} else {falhas++;System.out.println("FALHA "+nome+"  "+info);} }
    static List<String> L(String... s){return Arrays.asList(s);}
    static class Cb implements MainActivity.Fetch {
        volatile boolean cancel=false; long cancelAfter=-1; long last=0, total=-1; int calls=0; long free=Long.MAX_VALUE;
        public boolean canceled(){ return cancel || (cancelAfter>0 && last>=cancelAfter); }
        public void connection(HttpURLConnection c){}
        public void progress(long d,long t){ last=d; total=t; calls++; }
        public long freeSpace(){ return free; }
    }
    public static void main(String[] a) throws Exception {
        check("catalogo: release propria permitida",Catalogo.urlValida("https://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk"),"");
        check("catalogo: release versionada permitida",Catalogo.urlValida("https://github.com/luizemsaopaulo/teste/releases/download/v1.0/App.apk"),"");
        check("catalogo: host externo recusado",!Catalogo.urlValida("https://example.com/App.apk"),"");
        check("catalogo: outra conta recusada",!Catalogo.urlValida("https://github.com/outro/teste/releases/latest/download/App.apk"),"");
        check("catalogo: HTTP recusado",!Catalogo.urlValida("http://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk"),"");
        check("catalogo: URL com query recusada",!Catalogo.urlValida("https://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk?x=1"),"");

        catalogo();
        rede();

        File tmp=new File(a.length>0?a[0]:System.getProperty("java.io.tmpdir"),"ll14-testes"); tmp.mkdirs();

        // --- Favoritos de fábrica ---
        check("primeira instalação: UniTV e YouTube no início", MainActivity.normalizeFactory(new ArrayList<String>()).equals(L("factory:unitv","factory:youtube")), ""+MainActivity.normalizeFactory(new ArrayList<String>()));
        List<String> v13=L("com.netflix.ninja/.MainActivity","com.global.unitviptv/com.interactive.brasiliptv.ui.activity.WelcomeActivity","com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity","org.videolan.vlc/.StartActivity");
        List<String> r=MainActivity.normalizeFactory(v13);
        check("atualização 1.3: substitui na mesma posição", r.equals(L("com.netflix.ninja/.MainActivity","factory:unitv","factory:youtube","org.videolan.vlc/.StartActivity")), ""+r);
        r=MainActivity.normalizeFactory(L("a.b/.X","com.global.unitviptv/A","com.global.unitviptv/B","factory:unitv"));
        check("sem duplicar UniTV", Collections.frequency(r,"factory:unitv")==1 && r.size()==3 && r.get(0).equals("a.b/.X"), ""+r);
        r=MainActivity.normalizeFactory(L("a.b/.X","c.d/.Y"));
        check("usuário sem UniTV/YouTube: adiciona no início e preserva os demais", r.equals(L("factory:unitv","factory:youtube","a.b/.X","c.d/.Y")), ""+r);
        r=MainActivity.normalizeFactory(L("x.y/.Z","factory:youtube","com.google.android.youtube/.Main","com.amazon.firetv.youtube/.M"));
        check("YouTube de várias versões vira um só", Collections.frequency(r,"factory:youtube")==1 && r.contains("factory:unitv"), ""+r);
        check("normalizar duas vezes não muda nada", MainActivity.normalizeFactory(MainActivity.normalizeFactory(v13)).equals(MainActivity.normalizeFactory(v13)), "");
        check("chave de fábrica por pacote", "factory:unitv".equals(MainActivity.factoryKeyFor("com.global.unitviptv/qualquer")) && MainActivity.factoryKeyFor("com.global.unitviptvx/a")==null && MainActivity.factoryKeyFor("org.vlc/a")==null, "");

        check("central nao e um favorito de fabrica", MainActivity.factoryKeyFor(MainActivity.UPDATE_KEY)==null, "");

        // --- Download pelo link permanente ---
        File part=new File(tmp,"UniTV.apk.part"); part.delete();
        Cb cb=new Cb(); long t0=System.nanoTime();
        long n=MainActivity.fetch(MainActivity.UNITV_URL,part,cb);
        long ms=(System.nanoTime()-t0)/1000000;
        check("download completo pelo link permanente", n>1000000 && n==part.length() && cb.total==n, "bytes="+n+" total="+cb.total);
        check("progresso informado várias vezes", cb.calls>3, "chamadas="+cb.calls);
        System.out.println("      tamanho="+n+" bytes, tempo="+ms+" ms");

        // assinatura e pacote do APK baixado (equivalente JVM da conferência feita no aparelho)
        String certSha=null; JarFile jf=new JarFile(part,true);
        try{ JarEntry e=jf.getJarEntry("AndroidManifest.xml"); java.io.InputStream in=jf.getInputStream(e); byte[] b=new byte[8192]; while(in.read(b)!=-1){} in.close();
             Certificate[] cs=e.getCertificates(); if(cs!=null&&cs.length>0) certSha=MainActivity.sha256(cs[0].getEncoded()); } finally { jf.close(); }
        check("certificado do APK baixado = certificado oficial embutido", MainActivity.UNITV_CERT.equals(certSha), "cert="+certSha);

        check("ABI arm64 compatível", MainActivity.abiProblem(part,new String[]{"arm64-v8a","armeabi-v7a"})==null, "");
        check("ABI armeabi-v7a (TV Box 32 bits) compatível", MainActivity.abiProblem(part,new String[]{"armeabi-v7a","armeabi"})==null, "");
        String x86=MainActivity.abiProblem(part,new String[]{"x86","x86_64"});
        check("ABI x86 recusada com mensagem clara", x86!=null && x86.contains("x86"), ""+x86);

        // --- Falhas ---
        File p2=new File(tmp,"x.part");
        try{ MainActivity.fetch("https://github.com/luizemsaopaulo/unitv-para-tv/releases/latest/download/NAO_EXISTE.apk",p2,new Cb()); check("link indisponível (404)",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("link indisponível (404) gera mensagem clara", e.getMessage().contains("não foi encontrado"), e.getMessage()); }
        try{ MainActivity.fetch("http://github.com/luizemsaopaulo/unitv-para-tv/releases/latest/download/UniTV.apk",p2,new Cb()); check("HTTP sem S bloqueado",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("HTTP sem S bloqueado", e.getMessage().contains("bloqueado"), e.getMessage()); }
        try{ MainActivity.fetch("https://example.com/UniTV.apk",p2,new Cb()); check("host fora do GitHub bloqueado",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("host fora do GitHub bloqueado", e.getMessage().contains("bloqueado"), e.getMessage()); }
        try{ MainActivity.fetch("https://host-que-nao-existe-ll14.invalid/x.apk",p2,new Cb()); check("sem internet / DNS",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("host inexistente bloqueado antes de conectar", e.getMessage().contains("bloqueado"), e.getMessage()); }
        // Sem rota até o servidor (porta fechada): simula aparelho sem internet / GitHub fora do ar.
        try{ MainActivity.fetch("https://github.com:1/luizemsaopaulo/unitv-para-tv/releases/latest/download/UniTV.apk",p2,new Cb()); check("sem conexão",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("sem conexão com o servidor gera mensagem clara", e.getMessage().contains("conectar")||e.getMessage().contains("lenta")||e.getMessage().contains("Sem conexão"), e.getMessage()); }
        // Servidor responde com erro (5xx): link temporariamente indisponível.
        try{ MainActivity.fetch("https://nao-existe-ll14.githubusercontent.com/UniTV.apk",p2,new Cb()); check("servidor com erro",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("servidor com erro ou sem DNS gera mensagem clara", e.getMessage().contains("código")||e.getMessage().contains("Sem conexão"), e.getMessage()); }
        Cb small=new Cb(); small.free=5L<<20;
        try{ MainActivity.fetch(MainActivity.UNITV_URL,p2,small); check("espaço insuficiente",false,"sem erro"); }
        catch(MainActivity.FetchError e){ check("espaço insuficiente detectado antes de baixar", e.getMessage().contains("Espaço insuficiente"), e.getMessage()); }
        Cb cancel=new Cb(); cancel.cancelAfter=2L<<20; p2.delete();
        long c=MainActivity.fetch(MainActivity.UNITV_URL,p2,cancel);
        check("download cancelado no meio para e não conclui", c==-1 && p2.length()<n, "ret="+c+" parcial="+p2.length());
        p2.delete(); part.delete(); tmp.delete();

        System.out.println();
        System.out.println("Resultado: "+ok+" OK, "+falhas+" falha(s)");
        System.exit(falhas==0?0:1);
    }

    static final String S64=new String(new char[64]).replace('\0','c'), C64=new String(new char[64]).replace('\0','d');
    static String entrada(String pacote,String cert,long vc,String extra){
        return "{\"name\":\"App\",\"package\":\""+pacote+"\",\"certificate_sha256\":\""+cert+"\",\"available\":true,\"versionName\":\"2.0\",\"versionCode\":"+vc+",\"url\":\"https://github.com/luizemsaopaulo/r/releases/download/v2/a.apk\",\"publishedAt\":\"2026-12-28T10:00:00Z\",\"size\":50000,\"sha256\":\""+S64+"\",\"minSdk\":21,\"maxSdk\":0,\"abis\":[]"+extra+"}";
    }
    static Catalogo cat(String... e) throws Exception{StringBuilder s=new StringBuilder();for(String x:e)s.append(s.length()>0?",":"").append(x);return Catalogo.ler("{\"schema\":2,\"revision\":3,\"catalogo\":["+s+"],\"fontes\":{\"luizemsaopaulo/r\":[\"v1\",\"v2\"],\"outro/x\":[\"v9\"]}}");}
    static void catalogo() throws Exception{
        String[] v7={"armeabi-v7a","armeabi"};
        Catalogo c=cat(entrada("br.luiz.x",C64,20,""));Catalogo.App a=c.apps.get(0);
        check("estado: mesma versao = ATUALIZADO",Catalogo.estado(a,20,25,v7)==Catalogo.Estado.ATUALIZADO,"");
        check("estado: instalada antiga = ATUALIZAR",Catalogo.estado(a,19,25,v7)==Catalogo.Estado.ATUALIZAR,"");
        check("estado: nao instalado = INSTALAR",Catalogo.estado(a,-1,25,v7)==Catalogo.Estado.INSTALAR,"");
        check("estado: instalada mais nova = SUPERIOR (sem downgrade)",Catalogo.estado(a,21,25,v7)==Catalogo.Estado.SUPERIOR,"");
        check("versionCode grande nao estoura",Catalogo.estado(cat(entrada("br.luiz.x",C64,5000000000L,"")).apps.get(0),2147483647L,25,v7)==Catalogo.Estado.ATUALIZAR,"");
        a.minSdk=26;
        check("estado: Android antigo = INCOMPATIVEL",Catalogo.estado(a,19,25,v7)==Catalogo.Estado.INCOMPATIVEL&&Catalogo.incompatibilidade(a,25,v7).contains("8.0"),""+Catalogo.incompatibilidade(a,25,v7));
        check("usa o SDK real: 24 = 7.0 e 25 = 7.1",Catalogo.android(24).equals("7.0")&&Catalogo.android(25).equals("7.1")&&Catalogo.android(36).equals("16"),"");
        a.minSdk=21;a.abis.add("arm64-v8a");
        check("estado: so 64 bits em box 32 bits = INCOMPATIVEL",Catalogo.estado(a,-1,25,v7)==Catalogo.Estado.INCOMPATIVEL,"");
        a.abis.add("armeabi-v7a");
        check("estado: APK com 32 bits serve no RK3229",Catalogo.estado(a,-1,25,v7)==Catalogo.Estado.INSTALAR,"");
        check("assinatura fixa do UniTV nao pode ser trocada pelo catalogo",cat(entrada("com.global.unitviptv",C64,99999,"")).apps.get(0).motivo!=null,"");
        check("assinatura oficial do UniTV aceita",cat(entrada("com.global.unitviptv",MainActivity.UNITV_CERT,99999,"")).apps.get(0).disponivel(),"");
        check("app sem versao = INDISPONIVEL",Catalogo.estado(cat("{\"name\":\"A\",\"package\":\"a.b\",\"available\":false}").apps.get(0),5,25,v7)==Catalogo.Estado.INDISPONIVEL,"");
        check("SHA-256 invalido bloqueia o app",!cat(entrada("br.luiz.x",C64,2,"").replace(S64,"zz")).apps.get(0).disponivel(),"");
        check("link fora do GitHub do dono bloqueia o app",!cat(entrada("br.luiz.x",C64,2,"").replace("luizemsaopaulo/r/","outro/r/")).apps.get(0).disponivel(),"");
        check("uma entrada ruim nao derruba as outras",cat(entrada("ruim",C64,2,""),entrada("br.luiz.x",C64,2,"")).apps.size()==1,"");
        check("icone com caminho suspeito ignorado",cat(entrada("br.luiz.x",C64,2,",\"icon\":\"../x.png\",\"icon_sha256\":\""+S64+"\"")).apps.get(0).icone.isEmpty(),"");
        check("fontes: so repositorios do dono",c.fontes.keySet().equals(new HashSet<String>(L("luizemsaopaulo/r"))),""+c.fontes);
        Catalogo.App velho=c.apps.get(0);String nv=entrada("br.luiz.x",C64,30,"");
        c.mesclar(cat(entrada("br.luiz.x",S64,99,""),entrada("br.luiz.novo",C64,5,"")),"luizemsaopaulo/r");
        check("fonte extra: assinatura diferente ou app nao autorizado sao ignorados",c.apps.size()==1&&c.apps.get(0)==velho,"");
        c.mesclar(cat(nv),"luizemsaopaulo/outro");
        check("fonte extra: link de outro repositorio ignorado",c.apps.get(0).codigo==20,"");
        c.mesclar(cat(entrada("br.luiz.x",C64,10,"")),"luizemsaopaulo/r");
        check("fonte extra: nunca rebaixa a versao",c.apps.get(0).codigo==20,"");
        c.mesclar(cat(nv),"luizemsaopaulo/r");
        check("fonte extra: versao mais nova entra na hora",c.apps.get(0).codigo==30,""+c.apps.get(0).codigo);
        String refs="001e# service=git-upload-pack\n00000155"+S64.substring(0,40)+" HEAD\0caps\n003d"+C64.substring(0,40)+" refs/heads/main\n0040"+S64.substring(0,40)+" refs/tags/v1\n0043"+S64.substring(0,40)+" refs/tags/v1^{}\n0040"+S64.substring(0,40)+" refs/tags/v3\n0000";
        check("commit atual do ramo",C64.substring(0,40).equals(Catalogo.commit(refs,"main"))&&Catalogo.commit(refs,"mai")==null,""+Catalogo.commit(refs,"main"));
        check("tags publicadas",Catalogo.tags(refs).equals(new HashSet<String>(L("v1","v3"))),""+Catalogo.tags(refs));
    }
    static void rede() throws Exception{
        check("raizes embutidas conferem com o SHA-256",GitHubHttp.embutidas().size()==Raizes.TODAS.length,"");
        javax.net.ssl.X509TrustManager so=GitHubHttp.validador(GitHubHttp.embutidas());
        javax.net.ssl.X509TrustManager nada=new javax.net.ssl.X509TrustManager(){
            public void checkClientTrusted(java.security.cert.X509Certificate[] c,String s){}
            public void checkServerTrusted(java.security.cert.X509Certificate[] c,String s) throws java.security.cert.CertificateException{throw new java.security.cert.CertificateException("Android antigo");}
            public java.security.cert.X509Certificate[] getAcceptedIssuers(){return new java.security.cert.X509Certificate[0];}};
        for(String h:new String[]{"github.com","raw.githubusercontent.com","api.github.com","release-assets.githubusercontent.com"})
            check("so com as raizes embutidas: "+h,tls(h,new GitHubHttp.Confianca(nada,so)),"");
        for(String h:new String[]{"expired.badssl.com","self-signed.badssl.com","untrusted-root.badssl.com"})
            check("certificado invalido recusado: "+h,!tls(h,new GitHubHttp.Confianca(GitHubHttp.validador(null),so)),"");
        String refs=new String(GitHubHttp.ler(Catalogo.enderecoRefs(Catalogo.REPO),null,524288),"UTF-8"),commit=Catalogo.commit(refs,"main");
        check("commit atual lido do GitHub",commit!=null,"");
        Catalogo c=Catalogo.ler(new String(GitHubHttp.ler("https://raw.githubusercontent.com/"+Catalogo.REPO+"/"+commit+"/apps.json",null,262144),"UTF-8"));
        StringBuilder s=new StringBuilder();boolean ok=c.apps.size()>=3;for(Catalogo.App x:c.apps){ok&=x.disponivel();s.append(x.nome).append(' ').append(x.versao).append("; ");}
        check("catalogo publicado valido: "+s,ok,"");
    }
    static boolean tls(String host,javax.net.ssl.TrustManager tm){
        try{javax.net.ssl.SSLContext x=javax.net.ssl.SSLContext.getInstance("TLS");x.init(null,new javax.net.ssl.TrustManager[]{tm},null);
            javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)new java.net.URL("https://"+host+"/").openConnection();c.setSSLSocketFactory(x.getSocketFactory());c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);c.getResponseCode();return true;
        }catch(Exception e){return false;}
    }
}
