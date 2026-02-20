package io.github.aicoder.config;

/**
 * Enterprise-specific configuration for on-premise LLM deployments.
 * Supports custom TLS certificates, proxy settings, and .whl-based cert
 * extraction.
 */
public class EnterpriseConfig {

    private String baseUrl; // Internal LLM API endpoint
    private String modelName; // Deployed model name (e.g., codellama-70b)
    private String apiKey; // Internal API token

    // Certificate config — direct path OR from .whl
    private String certPath; // Path to PEM/JKS certificate
    private String certPassword; // Keystore password (JKS only)
    private String whlPath; // Path to .whl file (auto-extracts certs)

    // Network
    private String proxyHost;
    private int proxyPort;
    private boolean tlsVerify = true; // false only for dev environments

    // --- Getters and Setters ---

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getCertPath() {
        return certPath;
    }

    public void setCertPath(String certPath) {
        this.certPath = certPath;
    }

    public String getCertPassword() {
        return certPassword;
    }

    public void setCertPassword(String certPassword) {
        this.certPassword = certPassword;
    }

    public String getWhlPath() {
        return whlPath;
    }

    public void setWhlPath(String whlPath) {
        this.whlPath = whlPath;
    }

    public String getProxyHost() {
        return proxyHost;
    }

    public void setProxyHost(String proxyHost) {
        this.proxyHost = proxyHost;
    }

    public int getProxyPort() {
        return proxyPort;
    }

    public void setProxyPort(int proxyPort) {
        this.proxyPort = proxyPort;
    }

    public boolean isTlsVerify() {
        return tlsVerify;
    }

    public void setTlsVerify(boolean tlsVerify) {
        this.tlsVerify = tlsVerify;
    }

    /**
     * Checks if this config uses a .whl file for certificate extraction.
     */
    public boolean usesWheelFile() {
        return whlPath != null && !whlPath.isBlank();
    }

    /**
     * Checks if this config has custom TLS settings that need to be applied.
     */
    public boolean hasCustomTls() {
        return usesWheelFile() || (certPath != null && !certPath.isBlank());
    }

    /**
     * Checks if a proxy is configured.
     */
    public boolean hasProxy() {
        return proxyHost != null && !proxyHost.isBlank() && proxyPort > 0;
    }
}
