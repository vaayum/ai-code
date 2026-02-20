package io.github.aicoder.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Extracts CA certificates and configuration from Python .whl files.
 * A .whl file is structurally a ZIP archive containing packages.
 *
 * This enables enterprise environments (banking, regulated) to distribute
 * internal CA certificates via their existing Python tooling (.whl packages)
 * without requiring a Python runtime on the machine running AICoder.
 *
 * Expected .whl structure:
 * enterprise_certs/
 * certs/
 * internal-ca.pem ← CA certificate (extracted)
 * intermediate-ca.pem ← Intermediate cert (extracted)
 * config.json ← Endpoint config (extracted)
 */
public class WheelExtractor {

    private static final Logger log = LoggerFactory.getLogger(WheelExtractor.class);

    private static final String[] CERT_EXTENSIONS = { ".pem", ".crt", ".cer", ".der" };
    private static final String[] CONFIG_FILES = { "config.json", "config.yml", "config.yaml", "endpoints.json" };

    private final List<Path> extractedCerts = new ArrayList<>();
    private Path extractedConfig = null;

    /**
     * Extract certificates and config from a .whl file.
     *
     * @param whlPath   path to the .whl file
     * @param targetDir directory to extract files into
     * @return this extractor with results
     * @throws IOException if extraction fails
     */
    public WheelExtractor extract(Path whlPath, Path targetDir) throws IOException {
        if (!Files.exists(whlPath)) {
            throw new IOException("Wheel file not found: " + whlPath);
        }

        Files.createDirectories(targetDir);

        log.info("Extracting from wheel: {}", whlPath);

        try (ZipFile zip = new ZipFile(whlPath.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();

                if (entry.isDirectory())
                    continue;

                // Check if this is a certificate file
                if (isCertificateFile(name)) {
                    Path certFile = targetDir.resolve(Path.of(name).getFileName());
                    Files.copy(zip.getInputStream(entry), certFile,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    extractedCerts.add(certFile);
                    log.info("Extracted certificate: {} → {}", name, certFile);
                }

                // Check if this is a config file
                if (isConfigFile(name)) {
                    Path configFile = targetDir.resolve(Path.of(name).getFileName());
                    Files.copy(zip.getInputStream(entry), configFile,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    extractedConfig = configFile;
                    log.info("Extracted config: {} → {}", name, configFile);
                }
            }
        }

        log.info("Extraction complete: {} certs, config={}", extractedCerts.size(),
                extractedConfig != null ? "found" : "none");
        return this;
    }

    /**
     * Get all extracted certificate file paths.
     */
    public List<Path> getExtractedCerts() {
        return extractedCerts;
    }

    /**
     * Get the extracted config file path, if any.
     */
    public Path getExtractedConfig() {
        return extractedConfig;
    }

    /**
     * Get the primary (first) certificate path, or null if none found.
     */
    public Path getPrimaryCert() {
        return extractedCerts.isEmpty() ? null : extractedCerts.get(0);
    }

    private boolean isCertificateFile(String name) {
        String lower = name.toLowerCase();
        for (String ext : CERT_EXTENSIONS) {
            if (lower.endsWith(ext))
                return true;
        }
        return false;
    }

    private boolean isConfigFile(String name) {
        String fileName = Path.of(name).getFileName().toString().toLowerCase();
        for (String config : CONFIG_FILES) {
            if (fileName.equals(config))
                return true;
        }
        return false;
    }
}
