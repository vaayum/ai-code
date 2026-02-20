package io.github.aicoder.config;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class WheelExtractorTest {

    @TempDir
    Path tempDir;

    @Test
    void extract_findsCertsFromWhl() throws IOException {
        // Create a mock .whl (ZIP) file with a PEM cert
        Path whlFile = tempDir.resolve("enterprise_certs-1.0.0-py3-none-any.whl");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(whlFile))) {
            // Add a fake PEM cert
            zos.putNextEntry(new ZipEntry("enterprise_certs/certs/internal-ca.pem"));
            zos.write("-----BEGIN CERTIFICATE-----\nMIIFake...\n-----END CERTIFICATE-----\n".getBytes());
            zos.closeEntry();

            // Add a config file
            zos.putNextEntry(new ZipEntry("enterprise_certs/config.json"));
            zos.write("{\"baseUrl\": \"https://llm.internal.bank.com/v1\"}".getBytes());
            zos.closeEntry();

            // Add a non-cert file (should be ignored)
            zos.putNextEntry(new ZipEntry("enterprise_certs/__init__.py"));
            zos.write("# init".getBytes());
            zos.closeEntry();
        }

        Path extractDir = tempDir.resolve("extracted");
        WheelExtractor extractor = new WheelExtractor();
        extractor.extract(whlFile, extractDir);

        // Should have found the cert
        assertEquals(1, extractor.getExtractedCerts().size());
        assertTrue(extractor.getExtractedCerts().get(0).toString().endsWith("internal-ca.pem"));

        // Should have found the config
        assertNotNull(extractor.getExtractedConfig());
        String configContent = Files.readString(extractor.getExtractedConfig());
        assertTrue(configContent.contains("llm.internal.bank.com"));
    }

    @Test
    void extract_nonExistentWhl_throwsException() {
        WheelExtractor extractor = new WheelExtractor();
        assertThrows(IOException.class,
                () -> extractor.extract(tempDir.resolve("nonexistent.whl"), tempDir.resolve("out")));
    }

    @Test
    void extract_whlWithNoCerts_returnsEmpty() throws IOException {
        Path whlFile = tempDir.resolve("empty.whl");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(whlFile))) {
            zos.putNextEntry(new ZipEntry("package/__init__.py"));
            zos.write("# no certs here".getBytes());
            zos.closeEntry();
        }

        WheelExtractor extractor = new WheelExtractor();
        extractor.extract(whlFile, tempDir.resolve("out"));
        assertTrue(extractor.getExtractedCerts().isEmpty());
        assertNull(extractor.getExtractedConfig());
    }
}
