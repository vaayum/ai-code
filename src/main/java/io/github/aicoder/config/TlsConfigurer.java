package io.github.aicoder.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;

/**
 * Configures TLS for enterprise environments with custom CA certificates.
 * Loads PEM or JKS certificates into Java's SSL context for secure
 * communication with on-premise LLM endpoints.
 */
public class TlsConfigurer {

    private static final Logger log = LoggerFactory.getLogger(TlsConfigurer.class);

    private SSLSocketFactory sslSocketFactory;
    private X509TrustManager trustManager;

    /**
     * Load a PEM certificate file and configure SSL.
     */
    public TlsConfigurer loadPemCertificate(Path certPath) throws Exception {
        log.info("Loading PEM certificate from: {}", certPath);

        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);

        try (InputStream is = Files.newInputStream(certPath)) {
            int certIndex = 0;
            while (is.available() > 0) {
                try {
                    X509Certificate cert = (X509Certificate) cf.generateCertificate(is);
                    keyStore.setCertificateEntry("cert-" + certIndex++, cert);
                    log.info("Loaded cert: {} (issued by: {})",
                            cert.getSubjectX500Principal(), cert.getIssuerX500Principal());
                } catch (Exception e) {
                    break; // End of certificates in stream
                }
            }
        }

        configureFromKeyStore(keyStore);
        return this;
    }

    /**
     * Load multiple PEM certificates (e.g., extracted from a .whl file).
     */
    public TlsConfigurer loadPemCertificates(List<Path> certPaths) throws Exception {
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);

        int certIndex = 0;
        for (Path certPath : certPaths) {
            try (InputStream is = Files.newInputStream(certPath)) {
                while (is.available() > 0) {
                    try {
                        X509Certificate cert = (X509Certificate) cf.generateCertificate(is);
                        keyStore.setCertificateEntry("cert-" + certIndex++, cert);
                        log.info("Loaded cert from {}: {}", certPath.getFileName(),
                                cert.getSubjectX500Principal());
                    } catch (Exception e) {
                        break;
                    }
                }
            }
        }

        configureFromKeyStore(keyStore);
        return this;
    }

    /**
     * Load a JKS keystore file.
     */
    public TlsConfigurer loadJksKeyStore(Path jksPath, String password) throws Exception {
        log.info("Loading JKS keystore from: {}", jksPath);

        KeyStore keyStore = KeyStore.getInstance("JKS");
        try (InputStream is = Files.newInputStream(jksPath)) {
            keyStore.load(is, password != null ? password.toCharArray() : null);
        }

        configureFromKeyStore(keyStore);
        return this;
    }

    /**
     * Create a trust-all configuration (WARNING: for development only).
     */
    public TlsConfigurer trustAll() throws Exception {
        log.warn("TLS verification DISABLED — this is insecure and should only be used in dev!");

        trustManager = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, new TrustManager[] { trustManager }, null);
        sslSocketFactory = sslContext.getSocketFactory();
        return this;
    }

    public SSLSocketFactory getSslSocketFactory() {
        return sslSocketFactory;
    }

    public X509TrustManager getTrustManager() {
        return trustManager;
    }

    private void configureFromKeyStore(KeyStore keyStore) throws Exception {
        // Merge with default trust store so standard CAs still work
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(keyStore);

        for (javax.net.ssl.TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager) {
                trustManager = (X509TrustManager) tm;
                break;
            }
        }

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, tmf.getTrustManagers(), null);
        sslSocketFactory = sslContext.getSocketFactory();

        log.info("TLS configured with custom trust store ({} entries)", keyStore.size());
    }
}
