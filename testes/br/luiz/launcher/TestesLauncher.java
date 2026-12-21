package br.luiz.launcher;

import java.io.File;
import java.net.HttpURLConnection;
import java.security.cert.Certificate;
import java.util.*;
import java.util.jar.*;

/** Testes de JVM das partes Java puras do Luiz Launcher 1.4 (rodam no PC, com android.jar só para carregar a classe). */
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
        check("catalogo: release propria permitida",MainActivity.validCatalogUrl("https://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk"),"");
        check("catalogo: release versionada permitida",MainActivity.validCatalogUrl("https://github.com/luizemsaopaulo/teste/releases/download/v1.0/App.apk"),"");
        check("catalogo: host externo recusado",!MainActivity.validCatalogUrl("https://example.com/App.apk"),"");
        check("catalogo: outra conta recusada",!MainActivity.validCatalogUrl("https://github.com/outro/teste/releases/latest/download/App.apk"),"");
        check("catalogo: HTTP recusado",!MainActivity.validCatalogUrl("http://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk"),"");
        check("catalogo: URL com query recusada",!MainActivity.validCatalogUrl("https://github.com/luizemsaopaulo/teste/releases/latest/download/App.apk?x=1"),"");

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

        check("link fixo Launcher Luiz", MainActivity.LAUNCHER_URL.equals("https://github.com/luizemsaopaulo/luiz-launcher/releases/latest/download/LuizLauncher.apk"), "");
        check("versao superior permitida", MainActivity.isNewerVersion(6,7), "");
        check("versao igual ou downgrade recusado", !MainActivity.isNewerVersion(7,7)&&!MainActivity.isNewerVersion(7,6), "");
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
}
