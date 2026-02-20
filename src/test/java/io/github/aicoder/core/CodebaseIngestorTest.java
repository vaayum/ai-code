package io.github.aicoder.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.model.embedding.EmbeddingModel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CodebaseIngestorTest {

    @TempDir
    Path tempDir;
    private EmbeddingModel embeddingModel;

    @BeforeEach
    void setup() {
        embeddingModel = new AllMiniLmL6V2EmbeddingModel();
    }

    @Test
    void ingest_parsesJavaFiles() throws IOException {
        Files.createDirectories(tempDir.resolve("src/main/java/com/app"));
        Files.writeString(tempDir.resolve("src/main/java/com/app/Calculator.java"), """
                package com.app;
                public class Calculator {
                    private int value;
                    public int add(int a, int b) { return a + b; }
                    public int subtract(int a, int b) { return a - b; }
                }
                """);

        CodebaseIngestor ingestor = new CodebaseIngestor(tempDir, embeddingModel);
        ingestor.ingest();
        assertTrue(ingestor.getTotalChunks() >= 3);
    }

    @Test
    void search_findsRelevantCode() throws IOException {
        Files.createDirectories(tempDir.resolve("src/main/java"));
        Files.writeString(tempDir.resolve("src/main/java/DatabaseService.java"), """
                package app;
                public class DatabaseService {
                    public void connectToDatabase(String url) { }
                    public void closeConnection() { }
                }
                """);

        CodebaseIngestor ingestor = new CodebaseIngestor(tempDir, embeddingModel);
        ingestor.ingest();
        assertTrue(ingestor.search("database connection", 3).contains("DatabaseService"));
    }

    @Test
    void ingest_skipsExcludedDirectories() throws IOException {
        Files.createDirectories(tempDir.resolve(".git"));
        Files.writeString(tempDir.resolve(".git/config"), "git");
        Files.createDirectories(tempDir.resolve("target/classes"));
        Files.writeString(tempDir.resolve("target/classes/App.class"), "bytecode");
        Files.writeString(tempDir.resolve("App.java"), "class App {}");

        CodebaseIngestor ingestor = new CodebaseIngestor(tempDir, embeddingModel);
        ingestor.ingest();
        assertEquals(1, ingestor.getTotalChunks());
    }

    @Test
    void ingest_handlesNonJavaFiles() throws IOException {
        Files.writeString(tempDir.resolve("pom.xml"), "<project/>");
        Files.writeString(tempDir.resolve("README.md"), "# Readme");

        CodebaseIngestor ingestor = new CodebaseIngestor(tempDir, embeddingModel);
        ingestor.ingest();
        assertEquals(2, ingestor.getTotalChunks());
    }
}
