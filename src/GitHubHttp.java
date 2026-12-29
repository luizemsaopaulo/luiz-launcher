package br.luiz.launcher;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Locale;
import javax.net.ssl.*;

/**
 * HTTPS com o GitHub. O certificado e sempre validado: primeiro com as autoridades do Android e, se ele nao as
 * conhece (Android 7.0 e anteriores nao confiam nas do GitHub atual), com as raizes publicas de {@link Raizes}.
 * O nome do servidor continua conferido pelo proprio HttpsURLConnection. Nunca aceita certificado sem raiz conhecida.
 */
final class GitHubHttp {
    private GitHubHttp() {}
    static final String AGENTE="LuizLauncher/1.8 (Android)";
    private static SSLSocketFactory fabrica;

    static class Falha extends IOException {
        final boolean semInternet;
        Falha(String m,boolean s){super(m);semInternet=s;}
    }

    static void preparar(HttpURLConnection c){
        if(!(c instanceof HttpsURLConnection))return;
        SSLSocketFactory f=fabrica();
        if(f!=null)((HttpsURLConnection)c).setSSLSocketFactory(f);
    }
    private static synchronized SSLSocketFactory fabrica(){
        if(fabrica==null)try{
            SSLContext ctx=SSLContext.getInstance("TLS");
            ctx.init(null,new TrustManager[]{new Confianca(validador(null),validador(embutidas()))},null);
            fabrica=ctx.getSocketFactory();
        }catch(Exception ignored){} // fica com a validacao padrao do Android
        return fabrica;
    }
    static X509TrustManager validador(KeyStore ks) throws Exception{
        TrustManagerFactory f=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());f.init(ks);
        for(TrustManager t:f.getTrustManagers())if(t instanceof X509TrustManager)return (X509TrustManager)t;
        throw new IllegalStateException();
    }
    static KeyStore embutidas() throws Exception{
        KeyStore ks=KeyStore.getInstance(KeyStore.getDefaultType());ks.load(null,null);
        CertificateFactory cf=CertificateFactory.getInstance("X.509");
        for(String[] r:Raizes.TODAS){
            // O CertificateFactory le PEM direto: dispensa android.util.Base64 (que nao existe nos testes de PC).
            byte[] pem=("-----BEGIN CERTIFICATE-----\n"+r[3].replaceAll("(.{64})","$1\n")+"\n-----END CERTIFICATE-----\n").getBytes("US-ASCII");
            X509Certificate x=(X509Certificate)cf.generateCertificate(new ByteArrayInputStream(pem));
            if(!r[1].equals(MainActivity.sha256(x.getEncoded())))throw new IllegalStateException(r[0]);
            ks.setCertificateEntry(r[0],x);
        }
        return ks;
    }
    static final class Confianca implements X509TrustManager{
        private final X509TrustManager sistema,extra;
        Confianca(X509TrustManager s,X509TrustManager e){sistema=s;extra=e;}
        public void checkClientTrusted(X509Certificate[] c,String a) throws CertificateException{throw new CertificateException();}
        public void checkServerTrusted(X509Certificate[] c,String a) throws CertificateException{
            try{sistema.checkServerTrusted(c,a);return;}catch(CertificateException|RuntimeException ignored){}
            extra.checkServerTrusted(c,a);
        }
        public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
    }

    private static boolean hostPermitido(String h){
        h=String.valueOf(h).toLowerCase(Locale.US);
        return h.equals("github.com")||h.equals("api.github.com")||h.equals("raw.githubusercontent.com");
    }
    /** Le um arquivo pequeno, sem cache e sem seguir redirecionamentos. */
    static byte[] ler(String endereco,String aceita,int limite) throws Falha{
        HttpURLConnection c=null;
        try{
            URL u=new URL(endereco);
            if(!"https".equals(u.getProtocol())||!hostPermitido(u.getHost()))throw new Falha("Endereço não permitido.",false);
            c=(HttpURLConnection)u.openConnection();preparar(c);
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setUseCaches(false);
            c.setRequestProperty("User-Agent",AGENTE);c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("Pragma","no-cache");
            if(aceita!=null)c.setRequestProperty("Accept",aceita);
            int cod=c.getResponseCode();
            if(cod!=200)throw new Falha("O GitHub respondeu com o código "+cod+". Tente novamente mais tarde.",false);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){
                byte[] b=new byte[8192];int r;
                while((r=in.read(b))!=-1){if(out.size()+r>limite)throw new Falha("Resposta do GitHub maior que o esperado.",false);out.write(b,0,r);}
            }
            return out.toByteArray();
        }catch(Falha e){throw e;}
        catch(java.net.UnknownHostException|java.net.ConnectException|java.net.NoRouteToHostException e){throw new Falha("Sem conexão com a internet. Confira o Wi-Fi ou o cabo de rede.",true);}
        catch(java.net.SocketTimeoutException e){throw new Falha("A internet está lenta demais ou sem resposta.",true);}
        catch(SSLHandshakeException|SSLPeerUnverifiedException e){throw new Falha("Não foi possível criar uma conexão segura. Confira se a data e a hora do aparelho estão corretas.",false);}
        catch(Exception e){throw new Falha("A conexão com o GitHub foi interrompida.",true);}
        finally{if(c!=null)try{c.disconnect();}catch(Exception ignored){}}
    }
}
