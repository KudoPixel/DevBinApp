package com.example.core.completion;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Isolated Java Auto-Import Injection Module.
 * Responsibility: Inspect Java source code for an existing import of a target FQCN,
 * and if missing, insert the import statement in the standard header position while
 * preserving the exact cursor position in the active editor buffer.
 */
public final class JavaAutoImportModule {

    private static final Pattern PACKAGE_DECL_PATTERN = Pattern.compile(
            "(?m)^[ \\t]*package\\s+([a-zA-Z0-9_.]+)\\s*;[ \\t]*$"
    );

    private static final Pattern IMPORT_DECL_PATTERN = Pattern.compile(
            "(?m)^[ \\t]*import\\s+(?:static\\s+)?([a-zA-Z0-9_.*]+)\\s*;[ \\t]*$"
    );

    public static final class AutoImportResult {
        private final String sourceCode;
        private final int cursorOffset;
        private final boolean importAdded;
        private final String importedFqcn;

        public AutoImportResult(
                String sourceCode,
                int cursorOffset,
                boolean importAdded,
                String importedFqcn
        ) {
            this.sourceCode = sourceCode != null ? sourceCode : "";
            this.cursorOffset = cursorOffset;
            this.importAdded = importAdded;
            this.importedFqcn = importedFqcn != null ? importedFqcn : "";
        }

        public String getSourceCode() {
            return sourceCode;
        }

        public int getCursorOffset() {
            return cursorOffset;
        }

        public boolean isImportAdded() {
            return importAdded;
        }

        public String getImportedFqcn() {
            return importedFqcn;
        }
    }

    public AutoImportResult ensureImported(
            String sourceCode,
            int cursorOffset,
            String requiredImportFqcn
    ) {
        String source = sourceCode != null ? sourceCode : "";
        int safeCursor = Math.max(0, Math.min(cursorOffset, source.length()));
        String fqcn = requiredImportFqcn != null ? requiredImportFqcn.trim() : "";

        if (fqcn.isEmpty() || !fqcn.contains(".") || fqcn.startsWith("java.lang.")) {
            return new AutoImportResult(source, safeCursor, false, "");
        }

        int lastDot = fqcn.lastIndexOf('.');
        String targetPkg = fqcn.substring(0, lastDot);

        // 1. Check if target class is in the same package as the current file
        Matcher pkgMatcher = PACKAGE_DECL_PATTERN.matcher(source);
        int packageLineEnd = -1;
        if (pkgMatcher.find()) {
            String currentFilePkg = pkgMatcher.group(1);
            packageLineEnd = pkgMatcher.end();
            if (targetPkg.equals(currentFilePkg)) {
                return new AutoImportResult(source, safeCursor, false, "");
            }
        }

        // 2. Check existing imports (exact match or wildcard match) and find last import position
        String wildcardTarget = targetPkg + ".*";
        Matcher importMatcher = IMPORT_DECL_PATTERN.matcher(source);
        int lastImportLineEnd = -1;
        while (importMatcher.find()) {
            String existingImport = importMatcher.group(1);
            if (fqcn.equals(existingImport) || wildcardTarget.equals(existingImport)) {
                return new AutoImportResult(source, safeCursor, false, "");
            }
            lastImportLineEnd = importMatcher.end();
        }

        // 3. Insert the new import statement in the standard location
        String importStatement = "import " + fqcn + ";";
        StringBuilder updated = new StringBuilder(source);
        int insertionIndex;
        String insertionText;

        if (lastImportLineEnd >= 0) {
            insertionIndex = lastImportLineEnd;
            insertionText = "\n" + importStatement;
        } else if (packageLineEnd >= 0) {
            insertionIndex = packageLineEnd;
            if (packageLineEnd < source.length() && source.charAt(packageLineEnd) == '\n') {
                insertionIndex = packageLineEnd + 1;
                insertionText = "\n" + importStatement + "\n";
            } else {
                insertionText = "\n\n" + importStatement;
            }
        } else {
            insertionIndex = 0;
            insertionText = importStatement + "\n\n";
        }

        updated.insert(insertionIndex, insertionText);
        int adjustedCursor = safeCursor;
        if (insertionIndex <= safeCursor) {
            adjustedCursor += insertionText.length();
        }
        String finalText = updated.toString();
        adjustedCursor = Math.max(0, Math.min(adjustedCursor, finalText.length()));

        return new AutoImportResult(finalText, adjustedCursor, true, fqcn);
    }
}
