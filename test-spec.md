# Test Spec: Add a getBuildInfo() Tool to BuildTools

## Overview
Add a new tool method `getBuildInfo()` to `BuildTools.java` that returns a structured summary
of the detected build system, project root, and timeout setting as a formatted string.

## Requirements

### Method Signature
```java
@Tool("Returns a structured summary of the build configuration for this project.")
public String getBuildInfo()
```

### Return Format
The method must return a multi-line string in exactly this format:
```
Build Configuration:
  System:   <detected build system>
  Root:     <project root path>
  Timeout:  <BUILD_TIMEOUT_SECONDS>s
```

## Constraints
- Do NOT modify any existing method signatures
- The method must be placed after `getBuildSystem()` and before `compileProject()`
- Use `String.format()` for formatting, not string concatenation
