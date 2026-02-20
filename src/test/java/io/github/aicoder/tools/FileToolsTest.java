package io.github.aicoder.tools;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FileToolsTest {

    @TempDir
    Path tempDir;
    private FileTools fileTools;

    @BeforeEach
    void setup() {
        fileTools = new FileTools(tempDir);
    }

    @Test
    void readFile_existingFile_returnsContentWithLineNumbers() throws IOException {
        Files.writeString(tempDir.resolve("Test.java"), "public class Test {\n    int x = 1;\n}");
        String result = fileTools.readFile("Test.java");
        assertTrue(result.contains("1 | public class Test {"));
        assertTrue(result.contains("2 |     int x = 1;"));
    }

    @Test
    void readFile_nonExistentFile_returnsError() {
        assertTrue(fileTools.readFile("NoFile.java").startsWith("ERROR:"));
    }

    @Test
    void readFile_pathTraversal_returnsError() {
        assertTrue(fileTools.readFile("../../etc/passwd").contains("ERROR"));
    }

    @Test
    void createFile_newFile_createsSuccessfully() {
        assertTrue(fileTools.createFile("New.java", "class New {}").startsWith("SUCCESS"));
        assertTrue(Files.exists(tempDir.resolve("New.java")));
    }

    @Test
    void createFile_existingFile_returnsError() throws IOException {
        Files.writeString(tempDir.resolve("Existing.java"), "content");
        assertTrue(fileTools.createFile("Existing.java", "new").startsWith("ERROR"));
    }

    @Test
    void createFile_nestedPath_createsParentDirs() {
        assertTrue(fileTools.createFile("src/main/java/App.java", "class App {}").startsWith("SUCCESS"));
        assertTrue(Files.exists(tempDir.resolve("src/main/java/App.java")));
    }

    @Test
    void updateFile_exactMatch_replacesSuccessfully() throws IOException {
        Files.writeString(tempDir.resolve("App.java"), "public class App {\n    int x = 1;\n    int y = 2;\n}");
        String result = fileTools.updateFile("App.java", "int x = 1;", "int x = 42;");
        assertTrue(result.startsWith("SUCCESS"));
        assertTrue(Files.readString(tempDir.resolve("App.java")).contains("int x = 42;"));
    }

    @Test
    void updateFile_noMatch_returnsError() throws IOException {
        Files.writeString(tempDir.resolve("App.java"), "class App {}");
        assertTrue(fileTools.updateFile("App.java", "nonexistent", "replace").startsWith("ERROR"));
    }

    @Test
    void updateFile_multipleMatches_returnsError() throws IOException {
        Files.writeString(tempDir.resolve("Dup.java"), "int x = 1;\nint y = 2;\nint x = 1;");
        assertTrue(fileTools.updateFile("Dup.java", "int x = 1;", "int x = 99;").contains("2 occurrences"));
    }

    @Test
    void updateFile_multiLineBlock_worksCorrectly() throws IOException {
        String original = "public void analyze() {\n    System.out.println(\"Start\");\n}";
        Files.writeString(tempDir.resolve("A.java"), original);
        String result = fileTools.updateFile("A.java", original,
                "public void analyze() {\n    log.info(\"Starting...\");\n}");
        assertTrue(result.startsWith("SUCCESS"));
    }

    @Test
    void listFiles_returnsFileList() throws IOException {
        Files.createDirectories(tempDir.resolve("src/main/java"));
        Files.writeString(tempDir.resolve("src/main/java/App.java"), "class App {}");
        assertTrue(fileTools.listFiles(".").contains("App.java"));
    }

    // --- Dry-run mode tests ---

    @Test
    void dryRun_createFile_doesNotWrite() {
        FileTools dryRunTools = new FileTools(tempDir, true);
        String result = dryRunTools.createFile("DryNew.java", "content");
        assertTrue(result.startsWith("DRY-RUN"));
        assertFalse(Files.exists(tempDir.resolve("DryNew.java")));
    }

    @Test
    void dryRun_updateFile_doesNotModify() throws IOException {
        Files.writeString(tempDir.resolve("DryApp.java"), "int x = 1;");
        FileTools dryRunTools = new FileTools(tempDir, true);
        String result = dryRunTools.updateFile("DryApp.java", "int x = 1;", "int x = 2;");
        assertTrue(result.startsWith("DRY-RUN"));
        assertEquals("int x = 1;", Files.readString(tempDir.resolve("DryApp.java")));
    }
}
