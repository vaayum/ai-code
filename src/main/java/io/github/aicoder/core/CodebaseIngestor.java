package io.github.aicoder.core;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.loader.FileSystemDocumentLoader;
import dev.langchain4j.data.document.parser.TextDocumentParser;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * Codebase Ingestion and Semantic Search Engine.
 * Walks the project, parses Java files by AST, stores embeddings.
 */
public class CodebaseIngestor {

    private static final Logger log = LoggerFactory.getLogger(CodebaseIngestor.class);

    private static final Set<String> EXCLUDED_DIRS = Set.of(
            ".git", "target", "build", ".idea", ".vscode", "node_modules", ".gradle", "bin", "out");

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            ".java", ".xml", ".properties", ".yaml", ".yml", ".json", ".md", ".txt");

    private final Path projectRoot;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private int totalChunks = 0;

    public CodebaseIngestor(Path projectRoot, EmbeddingModel embeddingModel) {
        this.projectRoot = projectRoot;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = new InMemoryEmbeddingStore<>();
    }

    public void ingest() throws IOException {
        log.info("Starting codebase ingestion from: {}", projectRoot);
        long start = System.currentTimeMillis();

        List<Path> files = collectFiles();
        log.info("Found {} files to process", files.size());

        for (Path file : files) {
            try {
                List<TextSegment> segments = chunkFile(file);
                for (TextSegment segment : segments) {
                    Embedding embedding = embeddingModel.embed(segment).content();
                    embeddingStore.add(embedding, segment);
                    totalChunks++;
                }
            } catch (Exception e) {
                log.warn("Failed to process: {} - {}", file, e.getMessage());
            }
        }

        long elapsed = System.currentTimeMillis() - start;
        log.info("Ingestion complete: {} files, {} chunks in {}ms", files.size(), totalChunks, elapsed);
    }

    public String search(String query, int maxResults) {
        Embedding queryEmbedding = embeddingModel.embed(query).content();
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(maxResults)
                .minScore(0.5)
                .build();

        EmbeddingSearchResult<TextSegment> results = embeddingStore.search(request);

        if (results.matches().isEmpty()) {
            return "No relevant code found for: " + query;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(results.matches().size()).append(" relevant snippets:\n\n");

        for (var match : results.matches()) {
            TextSegment segment = match.embedded();
            sb.append("--- ").append(segment.metadata().getString("filePath"))
                    .append(" | ").append(segment.metadata().getString("type"))
                    .append(" | score: ").append(String.format("%.2f", match.score()))
                    .append(" ---\n")
                    .append(segment.text()).append("\n\n");
        }
        return sb.toString();
    }

    public EmbeddingStore<TextSegment> getEmbeddingStore() {
        return embeddingStore;
    }

    public EmbeddingModel getEmbeddingModel() {
        return embeddingModel;
    }

    public int getTotalChunks() {
        return totalChunks;
    }

    /**
     * Load a spec/design document (Markdown, text, or PDF) and return its
     * plain-text content.
     * Supports .md, .txt for text and .pdf via Apache PDFBox.
     *
     * @param specPath path to the design document
     * @return the plain-text content of the document
     * @throws IOException if the file cannot be read or the format is unsupported
     */
    public String loadSpecDocument(Path specPath) throws IOException {
        if (!Files.exists(specPath)) {
            throw new IOException("Spec file not found: " + specPath);
        }

        String fileName = specPath.getFileName().toString().toLowerCase();

        Document document;
        if (fileName.endsWith(".pdf")) {
            log.info("Loading PDF spec: {}", specPath);
            document = FileSystemDocumentLoader.loadDocument(specPath, new ApachePdfBoxDocumentParser());
        } else if (fileName.endsWith(".md") || fileName.endsWith(".txt") || fileName.endsWith(".rst")) {
            log.info("Loading text spec: {}", specPath);
            document = FileSystemDocumentLoader.loadDocument(specPath, new TextDocumentParser());
        } else {
            throw new IOException("Unsupported spec format: '" + fileName
                    + "'. Supported: .md, .txt, .rst, .pdf");
        }

        String content = document.text();
        log.info("Spec loaded: {} chars from {}", content.length(), specPath.getFileName());
        return content;
    }

    private List<Path> collectFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        Files.walkFileTree(projectRoot, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return EXCLUDED_DIRS.contains(dir.getFileName().toString())
                        ? FileVisitResult.SKIP_SUBTREE
                        : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String name = file.getFileName().toString();
                String ext = name.contains(".") ? name.substring(name.lastIndexOf(".")) : "";
                if (SUPPORTED_EXTENSIONS.contains(ext) && attrs.size() < 500_000) {
                    files.add(file);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return files;
    }

    private List<TextSegment> chunkFile(Path file) throws IOException {
        String content = Files.readString(file);
        String relativePath = projectRoot.relativize(file).toString();
        String ext = relativePath.substring(relativePath.lastIndexOf(".") + 1);

        if ("java".equals(ext)) {
            return chunkJavaFile(content, relativePath);
        }
        return List.of(TextSegment.from(content,
                Metadata.from("filePath", relativePath).put("type", "file")));
    }

    private List<TextSegment> chunkJavaFile(String content, String filePath) {
        List<TextSegment> segments = new ArrayList<>();
        JavaParser parser = new JavaParser();
        ParseResult<CompilationUnit> result = parser.parse(content);

        if (!result.isSuccessful() || result.getResult().isEmpty()) {
            segments.add(TextSegment.from(content,
                    Metadata.from("filePath", filePath).put("type", "file")));
            return segments;
        }

        CompilationUnit cu = result.getResult().get();

        for (ClassOrInterfaceDeclaration classDecl : cu.findAll(ClassOrInterfaceDeclaration.class)) {
            String className = classDecl.getNameAsString();

            // Class header chunk
            StringBuilder header = new StringBuilder();
            header.append("// Class: ").append(className).append("\n");
            header.append("package ").append(cu.getPackageDeclaration()
                    .map(p -> p.getNameAsString()).orElse("(default)")).append(";\n\n");
            classDecl.getAnnotations().forEach(a -> header.append(a.toString()).append("\n"));
            header.append(classDecl.isInterface() ? "interface " : "class ").append(className);
            classDecl.getExtendedTypes().forEach(t -> header.append(" extends ").append(t));
            classDecl.getImplementedTypes().forEach(t -> header.append(" implements ").append(t));
            header.append(" {\n");
            classDecl.getFields().forEach(f -> header.append("    ").append(f).append("\n"));
            header.append("}");

            segments.add(TextSegment.from(header.toString(),
                    Metadata.from("filePath", filePath).put("type", "class").put("className", className)));

            // Method chunks
            for (MethodDeclaration method : classDecl.getMethods()) {
                segments.add(TextSegment.from(
                        "// File: " + filePath + " | Class: " + className + "\n" + method,
                        Metadata.from("filePath", filePath)
                                .put("type", "method")
                                .put("className", className)
                                .put("methodName", method.getNameAsString())));
            }
        }

        if (segments.isEmpty()) {
            segments.add(TextSegment.from(content,
                    Metadata.from("filePath", filePath).put("type", "file")));
        }
        return segments;
    }
}
