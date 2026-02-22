package io.github.aicoder.tools;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * AST-aware refactoring tools exposed to the LLM agent.
 * Uses JavaParser to manipulate the AST directly, guaranteeing syntax-valid
 * edits.
 * Falls back gracefully with clear error messages.
 */
public class AstTools {

    private static final Logger log = LoggerFactory.getLogger(AstTools.class);
    private final Path projectRoot;

    public AstTools(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    // ────────────────────────────────────────────────────────────────
    // Tool 1: Add a new method to a class
    // ────────────────────────────────────────────────────────────────

    @Tool("Add a new method to a Java class. The method is inserted at the end of the class body. Returns the updated file preview.")
    public String addMethod(
            @P("Relative path to the Java file") String filePath,
            @P("Name of the class to add the method to") String className,
            @P("Complete method code, e.g. 'public int calculate(int x) { return x * 2; }'") String methodCode) {

        return withParsedFile(filePath, (cu, resolved) -> {
            ClassOrInterfaceDeclaration classDecl = findClass(cu, className);
            if (classDecl == null) {
                return "ERROR: Class '" + className + "' not found in " + filePath;
            }

            // Check if method already exists
            String methodName = extractMethodName(methodCode);
            if (methodName != null && classDecl.getMethodsByName(methodName).size() > 0) {
                return "ERROR: Method '" + methodName + "' already exists in " + className
                        + ". Use replaceMethodBody to modify it.";
            }

            // Parse and add the method
            try {
                MethodDeclaration method = StaticJavaParser.parseMethodDeclaration(methodCode);
                classDecl.addMember(method);
            } catch (Exception e) {
                return "ERROR: Failed to parse method code: " + e.getMessage()
                        + ". Ensure it's valid Java.";
            }

            return writeBack(cu, resolved, filePath, "Added method to " + className);
        });
    }

    // ────────────────────────────────────────────────────────────────
    // Tool 2: Replace the body of an existing method
    // ────────────────────────────────────────────────────────────────

    @Tool("Replace the body of an existing method in a Java class. Only the body is replaced, keeping the signature intact.")
    public String replaceMethodBody(
            @P("Relative path to the Java file") String filePath,
            @P("Name of the class containing the method") String className,
            @P("Name of the method to modify") String methodName,
            @P("New method body code (just the statements, without braces), e.g. 'return x * 2;'") String newBody) {

        return withParsedFile(filePath, (cu, resolved) -> {
            ClassOrInterfaceDeclaration classDecl = findClass(cu, className);
            if (classDecl == null) {
                return "ERROR: Class '" + className + "' not found in " + filePath;
            }

            var methods = classDecl.getMethodsByName(methodName);
            if (methods.isEmpty()) {
                return "ERROR: Method '" + methodName + "' not found in " + className
                        + ". Available methods: " + listMethodNames(classDecl);
            }

            // Replace the body of the first matching method
            MethodDeclaration method = methods.get(0);
            try {
                BlockStmt newBlock = StaticJavaParser.parseBlock("{ " + newBody + " }");
                method.setBody(newBlock);
            } catch (Exception e) {
                return "ERROR: Failed to parse new body: " + e.getMessage();
            }

            return writeBack(cu, resolved, filePath,
                    "Replaced body of " + className + "." + methodName + "()");
        });
    }

    // ────────────────────────────────────────────────────────────────
    // Tool 3: Add an import statement (deduplicated)
    // ────────────────────────────────────────────────────────────────

    @Tool("Add an import statement to a Java file. Duplicates are automatically skipped.")
    public String addImport(
            @P("Relative path to the Java file") String filePath,
            @P("Fully qualified import, e.g. 'java.util.List' or 'java.util.*'") String importName) {

        return withParsedFile(filePath, (cu, resolved) -> {
            // Check if import already exists
            boolean exists = cu.getImports().stream()
                    .anyMatch(imp -> imp.getNameAsString().equals(importName));

            if (exists) {
                return "SKIPPED: Import '" + importName + "' already exists in " + filePath;
            }

            boolean isAsterisk = importName.endsWith(".*");
            String cleanName = isAsterisk ? importName.replace(".*", "") : importName;
            cu.addImport(new ImportDeclaration(cleanName, false, isAsterisk));

            return writeBack(cu, resolved, filePath, "Added import: " + importName);
        });
    }

    // ────────────────────────────────────────────────────────────────
    // Tool 4: Add annotation to a class or method
    // ────────────────────────────────────────────────────────────────

    @Tool("Add an annotation to a class or method. If methodName is empty, annotates the class.")
    public String addAnnotation(
            @P("Relative path to the Java file") String filePath,
            @P("Name of the class") String className,
            @P("Name of the method (leave empty to annotate the class)") String methodName,
            @P("Annotation to add, e.g. '@Override' or '@Deprecated(since=\"2.0\")'") String annotation) {

        return withParsedFile(filePath, (cu, resolved) -> {
            ClassOrInterfaceDeclaration classDecl = findClass(cu, className);
            if (classDecl == null) {
                return "ERROR: Class '" + className + "' not found in " + filePath;
            }

            try {
                AnnotationExpr annotExpr = StaticJavaParser.parseAnnotation(annotation);

                if (methodName == null || methodName.isBlank()) {
                    // Annotate the class
                    classDecl.addAnnotation(annotExpr);
                    return writeBack(cu, resolved, filePath,
                            "Added " + annotation + " to class " + className);
                } else {
                    // Annotate a method
                    var methods = classDecl.getMethodsByName(methodName);
                    if (methods.isEmpty()) {
                        return "ERROR: Method '" + methodName + "' not found in " + className;
                    }
                    methods.get(0).addAnnotation(annotExpr);
                    return writeBack(cu, resolved, filePath,
                            "Added " + annotation + " to " + className + "." + methodName + "()");
                }
            } catch (Exception e) {
                return "ERROR: Failed to parse annotation: " + e.getMessage();
            }
        });
    }

    // ────────────────────────────────────────────────────────────────
    // Tool 5: Rename a symbol (class, method, or field) within a file
    // ────────────────────────────────────────────────────────────────

    @Tool("Rename all occurrences of a symbol (method, field, variable) within a Java file using text replacement. For cross-file renames, call this on each file.")
    public String renameSymbol(
            @P("Relative path to the Java file") String filePath,
            @P("Current name of the symbol") String oldName,
            @P("New name for the symbol") String newName) {

        Path resolved = projectRoot.resolve(filePath).normalize();
        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected.";
        }
        if (!Files.exists(resolved)) {
            return "ERROR: File not found: " + filePath;
        }

        try {
            String content = Files.readString(resolved);

            // Use word-boundary aware replacement to avoid partial matches
            String updated = content.replaceAll("\\b" + oldName + "\\b", newName);

            if (updated.equals(content)) {
                return "ERROR: Symbol '" + oldName + "' not found in " + filePath;
            }

            // Count replacements
            int count = 0;
            int idx = 0;
            while ((idx = content.indexOf(oldName, idx)) != -1) {
                count++;
                idx += oldName.length();
            }

            Files.writeString(resolved, updated);
            log.info("Renamed '{}' → '{}' in {} ({} occurrences)", oldName, newName, filePath, count);
            return "SUCCESS: Renamed '" + oldName + "' → '" + newName + "' in " + filePath
                    + " (" + count + " occurrences)";
        } catch (IOException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    // ────────────────────────────── Helpers ──────────────────────────────

    @FunctionalInterface
    private interface AstAction {
        String apply(CompilationUnit cu, Path resolved);
    }

    /**
     * Parse a Java file, apply an action, handle errors uniformly.
     */
    private String withParsedFile(String filePath, AstAction action) {
        // AST tools only support Java files
        if (!filePath.endsWith(".java")) {
            return "ERROR: AST tools only support .java files. Use updateFile for "
                    + filePath.substring(filePath.lastIndexOf('.') + 1).toUpperCase()
                    + " files.";
        }

        Path resolved = projectRoot.resolve(filePath).normalize();
        if (!resolved.startsWith(projectRoot)) {
            return "ERROR: Path traversal detected.";
        }
        if (!Files.exists(resolved)) {
            return "ERROR: File not found: " + filePath;
        }

        try {
            String content = Files.readString(resolved);
            JavaParser parser = new JavaParser();
            ParseResult<CompilationUnit> result = parser.parse(content);

            if (!result.isSuccessful() || result.getResult().isEmpty()) {
                return "ERROR: Failed to parse " + filePath + ". File may have syntax errors.";
            }

            CompilationUnit cu = result.getResult().get();
            return action.apply(cu, resolved);
        } catch (IOException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    /**
     * Find a class by name within a CompilationUnit.
     */
    private ClassOrInterfaceDeclaration findClass(CompilationUnit cu, String className) {
        return cu.findAll(ClassOrInterfaceDeclaration.class).stream()
                .filter(c -> c.getNameAsString().equals(className))
                .findFirst()
                .orElse(null);
    }

    /**
     * Write the modified AST back to disk.
     */
    private String writeBack(CompilationUnit cu, Path resolved, String filePath, String description) {
        try {
            String updatedCode = cu.toString();
            Files.writeString(resolved, updatedCode);
            log.info("AST edit: {} — {}", filePath, description);
            return "SUCCESS: " + description + " in " + filePath;
        } catch (IOException e) {
            return "ERROR: Failed to write file: " + e.getMessage();
        }
    }

    /**
     * Extract method name from a method declaration string.
     */
    private String extractMethodName(String methodCode) {
        try {
            MethodDeclaration m = StaticJavaParser.parseMethodDeclaration(methodCode);
            return m.getNameAsString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * List all method names in a class (for error messages).
     */
    private String listMethodNames(ClassOrInterfaceDeclaration classDecl) {
        return classDecl.getMethods().stream()
                .map(MethodDeclaration::getNameAsString)
                .reduce((a, b) -> a + ", " + b)
                .orElse("(none)");
    }
}
