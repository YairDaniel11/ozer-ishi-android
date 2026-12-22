package il.ozerishi;

import android.os.Build;

import org.conscrypt.Conscrypt;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * חיבור מאובטח באנדרואיד ישן (לפני 5.0). ההצפנה המובנית בו לא מכירה את הצפנים ש-GitHub ואתרים אחרים
 * דורשים היום (GCM), ולכן בדיקת העדכון והורדת הספרים נכשלו בו תמיד ב"החיבור המאובטח נכשל" - גם אחרי
 * הפעלת TLS 1.2 (נבדק באמולטור 4.4.2). כאן החיבור נעשה דרך Conscrypt שמגיעה עם האפליקציה.
 *
 * אמון: קודם התעודות של הטלפון עצמו (כולל תעודה של סינון רשת שהותקנה בו), ורק אם אין התאמה - גם תעודות
 * השורש הציבוריות שב-net/roots.pem, שיצאו אחרי אנדרואיד 4.4.
 */
final class ModernTls extends SSLSocketFactory {
    private static ModernTls one;
    private static boolean failed;

    private final SSLSocketFactory base;

    private ModernTls() throws Exception {
        SSLContext c = SSLContext.getInstance("TLS", Conscrypt.newProvider());
        c.init(null, new TrustManager[]{new Trust(manager(null), manager(extraRoots()))}, null);
        base = c.getSocketFactory();
    }

    /** null: לא צריך (אנדרואיד 5 ומעלה), או שהספרייה לא נטענה - ואז נשארים עם החיבור הרגיל. */
    static synchronized SSLSocketFactory get() {
        if (Build.VERSION.SDK_INT >= 21 || failed) return null;
        if (one == null) {
            try {
                one = new ModernTls();
            } catch (Throwable t) {
                failed = true;
                android.util.Log.w("ozerishi", "ModernTls", t);
            }
        }
        return one;
    }

    private static X509TrustManager manager(KeyStore ks) throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(ks);
        for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new CertificateException("אין מנהל תעודות");
    }

    private static KeyStore extraRoots() throws Exception {
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        int n = 0;
        for (X509Certificate c : roots()) ks.setCertificateEntry("root" + n++, c);
        return ks;
    }

    /** התעודות שבקובץ; שורות שמתחילות ב-# הן הערות (הקורא של 4.4 לא מקבל טקסט בין התעודות). */
    static List<X509Certificate> roots() throws Exception {
        List<X509Certificate> out = new ArrayList<>();
        InputStream in = ModernTls.class.getResourceAsStream("/net/roots.pem");
        if (in == null) return out;
        String all;
        try {
            all = Files.readUtf8(in);
        } finally {
            in.close();
        }
        CertificateFactory f = CertificateFactory.getInstance("X.509");
        final String end = "-----END CERTIFICATE-----";
        for (int a = all.indexOf("-----BEGIN"), b; a >= 0 && (b = all.indexOf(end, a)) > 0; a = all.indexOf("-----BEGIN", b)) {
            out.add((X509Certificate) f.generateCertificate(
                    new ByteArrayInputStream(all.substring(a, b + end.length()).getBytes("US-ASCII"))));
        }
        return out;
    }

    private static final class Trust implements X509TrustManager {
        private final X509TrustManager phone;
        private final X509TrustManager extra;

        Trust(X509TrustManager phone, X509TrustManager extra) {
            this.phone = phone;
            this.extra = extra;
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
            phone.checkClientTrusted(chain, type);
        }

        @Override public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
            try {
                phone.checkServerTrusted(chain, type);
            } catch (CertificateException e) {
                try {
                    extra.checkServerTrusted(chain, type);
                } catch (CertificateException e2) {
                    throw e;
                }
            }
        }

        @Override public X509Certificate[] getAcceptedIssuers() {
            return phone.getAcceptedIssuers();
        }
    }

    /**
     * SNI: בלי שם השרת אתרים משותפים מחזירים תעודה לא נכונה. ב-4.4 Conscrypt עוטפת את החיבור במחלקה של
     * הטלפון (KitKatPlatformOpenSSLSocketImplAdapter), והטלפון שולח את השם בעצמו - שם setHostname זורקת.
     */
    private static Socket named(Socket s, String host) {
        if (s instanceof SSLSocket && host != null && Conscrypt.isConscrypt((SSLSocket) s)) Conscrypt.setHostname((SSLSocket) s, host);
        return s;
    }

    @Override public String[] getDefaultCipherSuites() { return base.getDefaultCipherSuites(); }
    @Override public String[] getSupportedCipherSuites() { return base.getSupportedCipherSuites(); }
    @Override public Socket createSocket(Socket s, String host, int port, boolean auto) throws IOException { return named(base.createSocket(s, host, port, auto), host); }
    @Override public Socket createSocket(String host, int port) throws IOException { return named(base.createSocket(host, port), host); }
    @Override public Socket createSocket(String host, int port, InetAddress la, int lp) throws IOException { return named(base.createSocket(host, port, la, lp), host); }
    @Override public Socket createSocket(InetAddress host, int port) throws IOException { return base.createSocket(host, port); }
    @Override public Socket createSocket(InetAddress a, int port, InetAddress la, int lp) throws IOException { return base.createSocket(a, port, la, lp); }
}
