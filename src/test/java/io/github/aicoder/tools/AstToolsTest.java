package io.github.aicoder.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AstToolsTest {

    @TempDir
    Path tempDir;

    @Test
    void addImport_addsImportToSimpleJavaFile() throws IOException {
        // Create a simple Java file without the import
        String simpleJavaContent = """
            package com.example;
            
            public class SimpleClass {
                public void doSomething() {
                    System.out.println("Hello");
                }
            }
            """;
        
        Path testFile = tempDir.resolve("SimpleClass.java");
        Files.writeString(testFile, simpleJavaContent);
        
        // Create AstTools with tempDir as project root
        AstTools astTools = new AstTools(tempDir);
        
        // Add an import
        String result = astTools.addImport("SimpleClass.java", "java.util.List");
        
        // Verify success
        assertTrue(result.startsWith("SUCCESS: Added import: java.util.List"));
        
        // Read the file back and verify the import was added
        String updatedContent = Files.readString(testFile);
        assertTrue(updatedContent.contains("import java.util.List;"));
        
        // Verify the import is in the correct position (after package, before class)
        String[] lines = updatedContent.split("\n");
        boolean foundPackage = false;
        boolean foundImport = false;
        boolean foundClass = false;
        
        for (String line : lines) {
            if (line.contains("package com.example;")) {
                foundPackage = true;
            }
            if (line.contains("import java.util.List;")) {
                foundImport = true;
                assertTrue(foundPackage, "Import should be after package declaration");
                assertFalse(foundClass, "Import should be before class declaration");
            }
            if (line.contains("public class SimpleClass")) {
                foundClass = true;
                assertTrue(foundImport, "Class should be after import");
            }
        }
        
        assertTrue(foundPackage, "Package declaration should remain");
        assertTrue(foundImport, "Import should be added");
        assertTrue(foundClass, "Class declaration should remain");
    }
}