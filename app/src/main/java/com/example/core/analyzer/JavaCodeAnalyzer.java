package com.example.core.analyzer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Single-pass structural Java code analyzer & multi-class member extractor.
 * Responsibility: Inspect Java source text and produce:
 * 1. An {@link AnalysisSnapshot} containing symbols (package, imports, classes, methods, fields)
 *    and structural diagnostics.
 * 2. Scope-accurate {@link ParsedClassInfo} models for every top-level, secondary, or inner class
 *    in the source buffer so code completion resolves methods/fields on any user-defined class.
 */
public final class JavaCodeAnalyzer {

    public static final class ParsedClassInfo {
        private final String packageName;
        private final String simpleName;
        private final String fqcn;
        private final String superClassName;
        private final String kindLabel;
        private final List<CodeSymbol> methods;
        private final List<CodeSymbol> fields;

        public ParsedClassInfo(
                String packageName,
                String simpleName,
                String fqcn,
                String superClassName,
                String kindLabel,
                List<CodeSymbol> methods,
                List<CodeSymbol> fields
        ) {
            this.packageName = packageName;
            this.simpleName = simpleName;
            this.fqcn = fqcn;
            this.superClassName = superClassName;
            this.kindLabel = kindLabel;
            this.methods = methods;
            this.fields = fields;
        }

        public String getPackageName() {
            return packageName;
        }

        public String getSimpleName() {
            return simpleName;
        }

        public String getFqcn() {
            return fqcn;
        }

        public String getSuperClassName() {
            return superClassName;
        }

        public String getKindLabel() {
            return kindLabel;
        }

        public List<CodeSymbol> getMethods() {
            return methods;
        }

        public List<CodeSymbol> getFields() {
            return fields;
        }
    }

    private static final class ActiveClassScope {
        final String simpleName;
        final String superClassName;
        final String kindLabel;
        int bodyBraceDepth; // -1 until the opening '{' of the class is seen
        final List<CodeSymbol> methods = new ArrayList<>();
        final List<CodeSymbol> fields = new ArrayList<>();

        ActiveClassScope(String simpleName, String superClassName, String kindLabel, int bodyBraceDepth) {
            this.simpleName = simpleName;
            this.superClassName = superClassName;
            this.kindLabel = kindLabel;
            this.bodyBraceDepth = bodyBraceDepth;
        }
    }

    private static final AnalysisSnapshot EMPTY_SNAPSHOT =
            new AnalysisSnapshot("", "", Collections.emptyList(), Collections.emptyList(), 1, 0, 0);

    private volatile String cachedAnalyzeSource;
    private volatile int cachedAnalyzeHash;
    private volatile AnalysisSnapshot cachedAnalyzeSnapshot;

    private volatile String cachedExtractSource;
    private volatile int cachedExtractHash;
    private volatile List<ParsedClassInfo> cachedExtractClasses;

    public AnalysisSnapshot analyze(String source) {
        if (source == null || source.isEmpty()) {
            return EMPTY_SNAPSHOT;
        }

        int sourceHash = source.hashCode();
        String prevSource = cachedAnalyzeSource;
        AnalysisSnapshot prevSnap = cachedAnalyzeSnapshot;
        if (prevSnap != null && prevSource != null
                && source.length() == prevSource.length()
                && sourceHash == cachedAnalyzeHash
                && source.equals(prevSource)) {
            return prevSnap;
        }

        List<String> lines = splitLinesFast(source);
        List<CodeSymbol> symbols = new ArrayList<>();
        List<CodeDiagnostic> diagnostics = new ArrayList<>();

        String packageName = "";
        String primaryTypeName = "";
        int braceBalance = 0;
        int parenBalance = 0;
        int lastOpenBraceLine = 1;
        int lastOpenParenLine = 1;
        boolean inBlockComment = false;

        Deque<ActiveClassScope> classScopeStack = new ArrayDeque<>();

        for (int i = 0; i < lines.size(); i++) {
            int lineNum = i + 1;
            String rawLine = lines.get(i);
            int braceDepthAtLineStart = braceBalance;
            boolean wasInBlockCommentAtStart = inBlockComment;

            StringBuilder cleanLineBuilder = new StringBuilder(rawLine.length());

            // Track braces & parens outside literals and comments, and build comment-free line
            boolean inString = false;
            boolean inChar = false;
            for (int cIdx = 0; cIdx < rawLine.length(); cIdx++) {
                char c = rawLine.charAt(cIdx);
                if (inBlockComment) {
                    if (c == '*' && cIdx + 1 < rawLine.length() && rawLine.charAt(cIdx + 1) == '/') {
                        inBlockComment = false;
                        cIdx++;
                    }
                    continue;
                }
                if (c == '\\' && (inString || inChar) && cIdx + 1 < rawLine.length()) {
                    cleanLineBuilder.append(c).append(rawLine.charAt(cIdx + 1));
                    cIdx++;
                    continue;
                }
                if (!inChar && c == '"') {
                    inString = !inString;
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (!inString && c == '\'') {
                    inChar = !inChar;
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (inString || inChar) {
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (c == '/' && cIdx + 1 < rawLine.length()) {
                    char next = rawLine.charAt(cIdx + 1);
                    if (next == '/') {
                        break;
                    } else if (next == '*') {
                        inBlockComment = true;
                        cIdx++;
                        continue;
                    }
                }
                cleanLineBuilder.append(c);
                if (c == '{') {
                    braceBalance++;
                    lastOpenBraceLine = lineNum;
                    ActiveClassScope top = classScopeStack.peek();
                    if (top != null && top.bodyBraceDepth == -1) {
                        top.bodyBraceDepth = braceBalance;
                    }
                } else if (c == '}') {
                    braceBalance--;
                    if (braceBalance < 0) {
                        diagnostics.add(new CodeDiagnostic(
                                CodeDiagnostic.Severity.ERROR,
                                "Unexpected closing brace '}' without matching '{'",
                                lineNum,
                                cIdx + 1
                        ));
                    }
                } else if (c == '(') {
                    parenBalance++;
                    lastOpenParenLine = lineNum;
                } else if (c == ')') {
                    parenBalance--;
                    if (parenBalance < 0) {
                        diagnostics.add(new CodeDiagnostic(
                                CodeDiagnostic.Severity.ERROR,
                                "Unexpected closing parenthesis ')'",
                                lineNum,
                                cIdx + 1
                        ));
                    }
                }
            }

            String trimmed = cleanLineBuilder.toString().trim();
            if (trimmed.isEmpty() || (wasInBlockCommentAtStart && inBlockComment)) {
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            // 1. Package declaration
            if (trimmed.startsWith("package ") && trimmed.endsWith(";")) {
                packageName = trimmed.substring(8, trimmed.length() - 1).trim();
                symbols.add(new CodeSymbol(CodeSymbol.Kind.PACKAGE, packageName, trimmed, "package", "default", lineNum));
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            // 2. Import declaration
            if (trimmed.startsWith("import ") && trimmed.endsWith(";")) {
                String imported = trimmed.substring(7, trimmed.length() - 1).replace("static ", "").trim();
                int lastDot = imported.lastIndexOf('.');
                String shortName = lastDot >= 0 ? imported.substring(lastDot + 1) : imported;
                symbols.add(new CodeSymbol(CodeSymbol.Kind.IMPORT, shortName, imported, "import", "public", lineNum));
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            // 3. Class / Interface / Enum declaration
            TypeHeaderInfo typeInfo = tryParseTypeHeader(trimmed, lineNum);
            if (typeInfo != null) {
                if (primaryTypeName.isEmpty()) {
                    primaryTypeName = typeInfo.symbol.getName();
                }
                symbols.add(typeInfo.symbol);
                int bodyDepth = trimmed.contains("{") ? (braceDepthAtLineStart + 1) : -1;
                classScopeStack.push(new ActiveClassScope(
                        typeInfo.symbol.getName(),
                        typeInfo.superClassName,
                        typeInfo.kindLabel,
                        bodyDepth
                ));
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            ActiveClassScope currentClass = classScopeStack.peek();
            boolean atClassBodyLevel = currentClass != null
                    && currentClass.bodyBraceDepth > 0
                    && braceDepthAtLineStart == currentClass.bodyBraceDepth;
            String enclosingClassName = currentClass != null ? currentClass.simpleName : primaryTypeName;

            // 4. Method declaration
            CodeSymbol methodSymbol = tryParseMethodDeclaration(trimmed, lineNum, enclosingClassName);
            if (methodSymbol != null) {
                symbols.add(methodSymbol);
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            // 5. Field declaration
            CodeSymbol fieldSymbol = tryParseFieldDeclaration(trimmed, lineNum, atClassBodyLevel);
            if (fieldSymbol != null) {
                symbols.add(fieldSymbol);
            }

            popClosedClassScopes(classScopeStack, braceBalance);
        }

        if (braceBalance > 0) {
            diagnostics.add(new CodeDiagnostic(
                    CodeDiagnostic.Severity.ERROR,
                    "Unclosed block: " + braceBalance + " missing '}' (opened near line " + lastOpenBraceLine + ")",
                    lastOpenBraceLine,
                    1
            ));
        }
        if (parenBalance > 0) {
            diagnostics.add(new CodeDiagnostic(
                    CodeDiagnostic.Severity.ERROR,
                    "Unclosed parenthesis '(' opened near line " + lastOpenParenLine,
                    lastOpenParenLine,
                    1
            ));
        }

        AnalysisSnapshot snapshot = new AnalysisSnapshot(
                packageName,
                primaryTypeName,
                symbols,
                diagnostics,
                lines.size(),
                braceBalance,
                parenBalance
        );
        cachedAnalyzeSource = source;
        cachedAnalyzeHash = sourceHash;
        cachedAnalyzeSnapshot = snapshot;
        return snapshot;
    }

    /**
     * Extracts all classes (top-level, secondary, and inner classes) along with their
     * scoped methods and fields from a Java source string.
     */
    public List<ParsedClassInfo> extractClasses(String source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }

        int sourceHash = source.hashCode();
        String prevSource = cachedExtractSource;
        List<ParsedClassInfo> prevClasses = cachedExtractClasses;
        if (prevClasses != null && prevSource != null
                && source.length() == prevSource.length()
                && sourceHash == cachedExtractHash
                && source.equals(prevSource)) {
            return prevClasses;
        }

        List<String> lines = splitLinesFast(source);
        String packageName = "";
        int braceBalance = 0;
        boolean inBlockComment = false;

        Deque<ActiveClassScope> classScopeStack = new ArrayDeque<>();
        Map<String, ActiveClassScope> collectedClasses = new LinkedHashMap<>();

        for (int i = 0; i < lines.size(); i++) {
            int lineNum = i + 1;
            String rawLine = lines.get(i);
            int braceDepthAtLineStart = braceBalance;
            boolean wasInBlockCommentAtStart = inBlockComment;

            StringBuilder cleanLineBuilder = new StringBuilder(rawLine.length());
            boolean inString = false;
            boolean inChar = false;

            for (int cIdx = 0; cIdx < rawLine.length(); cIdx++) {
                char c = rawLine.charAt(cIdx);
                if (inBlockComment) {
                    if (c == '*' && cIdx + 1 < rawLine.length() && rawLine.charAt(cIdx + 1) == '/') {
                        inBlockComment = false;
                        cIdx++;
                    }
                    continue;
                }
                if (c == '\\' && (inString || inChar) && cIdx + 1 < rawLine.length()) {
                    cleanLineBuilder.append(c).append(rawLine.charAt(cIdx + 1));
                    cIdx++;
                    continue;
                }
                if (!inChar && c == '"') {
                    inString = !inString;
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (!inString && c == '\'') {
                    inChar = !inChar;
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (inString || inChar) {
                    cleanLineBuilder.append(c);
                    continue;
                }
                if (c == '/' && cIdx + 1 < rawLine.length()) {
                    char next = rawLine.charAt(cIdx + 1);
                    if (next == '/') {
                        break;
                    } else if (next == '*') {
                        inBlockComment = true;
                        cIdx++;
                        continue;
                    }
                }
                cleanLineBuilder.append(c);
                if (c == '{') {
                    braceBalance++;
                    ActiveClassScope top = classScopeStack.peek();
                    if (top != null && top.bodyBraceDepth == -1) {
                        top.bodyBraceDepth = braceBalance;
                    }
                } else if (c == '}') {
                    braceBalance--;
                }
            }

            String trimmed = cleanLineBuilder.toString().trim();
            if (trimmed.isEmpty() || (wasInBlockCommentAtStart && inBlockComment)) {
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            if (trimmed.startsWith("package ") && trimmed.endsWith(";")) {
                packageName = trimmed.substring(8, trimmed.length() - 1).trim();
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            if (trimmed.startsWith("import ") && trimmed.endsWith(";")) {
                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            TypeHeaderInfo typeInfo = tryParseTypeHeader(trimmed, lineNum);
            if (typeInfo != null) {
                int bodyDepth = trimmed.contains("{") ? (braceDepthAtLineStart + 1) : -1;
                ActiveClassScope newScope = new ActiveClassScope(
                        typeInfo.symbol.getName(),
                        typeInfo.superClassName,
                        typeInfo.kindLabel,
                        bodyDepth
                );
                classScopeStack.push(newScope);
                collectedClasses.put(newScope.simpleName, newScope);

                // Also check if a single-line class body has inline members on the same line after '{'
                int openBraceIdx = trimmed.indexOf('{');
                int closeBraceIdx = trimmed.lastIndexOf('}');
                if (openBraceIdx >= 0 && closeBraceIdx > openBraceIdx) {
                    String inlineBody = trimmed.substring(openBraceIdx + 1, closeBraceIdx).trim();
                    if (!inlineBody.isEmpty()) {
                        parseInlineClassBodyMembers(inlineBody, lineNum, newScope);
                    }
                }

                popClosedClassScopes(classScopeStack, braceBalance);
                continue;
            }

            ActiveClassScope currentClass = classScopeStack.peek();
            if (currentClass != null) {
                boolean atClassBodyLevel = currentClass.bodyBraceDepth > 0
                        && braceDepthAtLineStart == currentClass.bodyBraceDepth;

                CodeSymbol methodSymbol = tryParseMethodDeclaration(trimmed, lineNum, currentClass.simpleName);
                if (methodSymbol != null) {
                    currentClass.methods.add(methodSymbol);
                    popClosedClassScopes(classScopeStack, braceBalance);
                    continue;
                }

                CodeSymbol fieldSymbol = tryParseFieldDeclaration(trimmed, lineNum, atClassBodyLevel);
                if (fieldSymbol != null) {
                    currentClass.fields.add(fieldSymbol);
                }
            }

            popClosedClassScopes(classScopeStack, braceBalance);
        }

        List<ParsedClassInfo> result = new ArrayList<>(collectedClasses.size());
        for (ActiveClassScope scope : collectedClasses.values()) {
            String fqcn = packageName.isEmpty() ? scope.simpleName : (packageName + "." + scope.simpleName);
            result.add(new ParsedClassInfo(
                    packageName,
                    scope.simpleName,
                    fqcn,
                    scope.superClassName,
                    scope.kindLabel,
                    Collections.unmodifiableList(new ArrayList<>(scope.methods)),
                    Collections.unmodifiableList(new ArrayList<>(scope.fields))
            ));
        }
        List<ParsedClassInfo> unmodifiable = Collections.unmodifiableList(result);
        cachedExtractSource = source;
        cachedExtractHash = sourceHash;
        cachedExtractClasses = unmodifiable;
        return unmodifiable;
    }

    private static List<String> splitLinesFast(String source) {
        int len = source.length();
        List<String> lines = new ArrayList<>(Math.max(16, len / 36));
        int start = 0;
        while (start <= len) {
            int nextNewline = source.indexOf('\n', start);
            if (nextNewline < 0) {
                lines.add(source.substring(start));
                break;
            }
            int end = (nextNewline > start && source.charAt(nextNewline - 1) == '\r')
                    ? nextNewline - 1
                    : nextNewline;
            lines.add(source.substring(start, end));
            start = nextNewline + 1;
        }
        return lines;
    }

    private static void parseInlineClassBodyMembers(String inlineBody, int lineNum, ActiveClassScope scope) {
        CodeSymbol m = tryParseMethodDeclaration(inlineBody, lineNum, scope.simpleName);
        if (m != null) {
            scope.methods.add(m);
            return;
        }
        CodeSymbol f = tryParseFieldDeclaration(inlineBody, lineNum, true);
        if (f != null) {
            scope.fields.add(f);
        }
    }

    private static void popClosedClassScopes(Deque<ActiveClassScope> stack, int currentBraceBalance) {
        while (!stack.isEmpty()) {
            ActiveClassScope top = stack.peek();
            if (top.bodyBraceDepth > 0 && currentBraceBalance < top.bodyBraceDepth) {
                stack.pop();
            } else {
                break;
            }
        }
    }

    /**
     * Resolves the enclosing method or class symbol for a 1-based cursor line number.
     */
    public String resolveActiveScopeBreadcrumb(AnalysisSnapshot snapshot, int cursorLine) {
        if (snapshot == null) {
            return "";
        }
        String pkg = snapshot.getPackageName();
        String activeClass = snapshot.getPrimaryTypeName();
        String activeMember = "";

        for (CodeSymbol symbol : snapshot.getSymbols()) {
            if (symbol.getLineNumber() <= cursorLine) {
                if (symbol.getKind() == CodeSymbol.Kind.CLASS
                        || symbol.getKind() == CodeSymbol.Kind.INTERFACE
                        || symbol.getKind() == CodeSymbol.Kind.ENUM) {
                    activeClass = symbol.getName();
                } else if (symbol.getKind() == CodeSymbol.Kind.METHOD) {
                    activeMember = symbol.getName() + "()";
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        if (!pkg.isEmpty()) {
            sb.append(pkg);
        }
        if (!activeClass.isEmpty()) {
            if (sb.length() > 0) sb.append(" › ");
            sb.append(activeClass);
        }
        if (!activeMember.isEmpty()) {
            if (sb.length() > 0) sb.append(" › ");
            sb.append(activeMember);
        }
        return sb.toString();
    }

    private static final class TypeHeaderInfo {
        final CodeSymbol symbol;
        final String superClassName;
        final String kindLabel;

        TypeHeaderInfo(CodeSymbol symbol, String superClassName, String kindLabel) {
            this.symbol = symbol;
            this.superClassName = superClassName;
            this.kindLabel = kindLabel;
        }
    }

    private static TypeHeaderInfo tryParseTypeHeader(String line, int lineNum) {
        int braceIdx = line.indexOf('{');
        String headerPart = braceIdx >= 0 ? line.substring(0, braceIdx) : line;
        headerPart = stripLeadingAnnotations(headerPart).trim();
        if (headerPart.isEmpty()) {
            return null;
        }
        String collapsed = collapseGenericSpaces(headerPart);
        String[] tokens = collapsed.split("\\s+");
        for (int i = 0; i < tokens.length - 1; i++) {
            String tok = tokens[i];
            if ("class".equals(tok) || "interface".equals(tok) || "enum".equals(tok) || "record".equals(tok)) {
                String rawName = tokens[i + 1];
                int genericIdx = rawName.indexOf('<');
                String cleanName = genericIdx > 0 ? rawName.substring(0, genericIdx) : rawName;
                int parenIdx = cleanName.indexOf('(');
                if (parenIdx > 0) {
                    cleanName = cleanName.substring(0, parenIdx);
                }
                if (!isValidJavaIdentifier(cleanName)) {
                    return null;
                }
                String superClass = "";
                for (int j = i + 2; j < tokens.length - 1; j++) {
                    if ("extends".equals(tokens[j])) {
                        String rawSuper = tokens[j + 1];
                        int lt = rawSuper.indexOf('<');
                        superClass = lt > 0 ? rawSuper.substring(0, lt) : rawSuper;
                        break;
                    }
                }
                CodeSymbol.Kind kind = "interface".equals(tok)
                        ? CodeSymbol.Kind.INTERFACE
                        : ("enum".equals(tok) ? CodeSymbol.Kind.ENUM : CodeSymbol.Kind.CLASS);
                String visibility = extractVisibility(tokens);
                CodeSymbol sym = new CodeSymbol(kind, cleanName, tok + " " + rawName, tok, visibility, lineNum);
                return new TypeHeaderInfo(sym, superClass, "record".equals(tok) ? "class" : tok);
            }
        }
        return null;
    }

    private static CodeSymbol tryParseMethodDeclaration(String line, int lineNum, String enclosingClassName) {
        String stripped = stripLeadingAnnotations(line).trim();
        if (stripped.isEmpty()) {
            return null;
        }
        if (stripped.startsWith("if ") || stripped.startsWith("if(")
                || stripped.startsWith("else ") || stripped.startsWith("else{")
                || stripped.startsWith("for ") || stripped.startsWith("for(")
                || stripped.startsWith("while ") || stripped.startsWith("while(")
                || stripped.startsWith("switch ") || stripped.startsWith("switch(")
                || stripped.startsWith("catch ") || stripped.startsWith("catch(")
                || stripped.startsWith("synchronized ") || stripped.startsWith("synchronized(")
                || stripped.startsWith("return ") || stripped.startsWith("return(")
                || stripped.startsWith("throw ") || stripped.startsWith("new ")
                || stripped.startsWith("super(") || stripped.startsWith("this(")) {
            return null;
        }

        int openParen = stripped.indexOf('(');
        if (openParen <= 0) {
            return null;
        }
        int closeParen = findMatchingCloseParen(stripped, openParen);
        if (closeParen < openParen) {
            return null;
        }

        String beforeParen = stripped.substring(0, openParen).trim();
        if (beforeParen.isEmpty()
                || beforeParen.contains("=")
                || beforeParen.contains(";")
                || beforeParen.contains("{")
                || beforeParen.contains("}")) {
            return null;
        }

        String afterParen = stripped.substring(closeParen + 1).trim();
        if (!afterParen.isEmpty()
                && !afterParen.startsWith("{")
                && !afterParen.startsWith("throws ")
                && !afterParen.equals(";")) {
            return null;
        }

        String collapsedBeforeParen = collapseGenericSpaces(beforeParen);
        String[] parts = collapsedBeforeParen.split("\\s+");
        if (parts.length < 2) {
            // Single token before '(' is either a constructor 'MyClass()' or a method call 'foo()'
            return null;
        }

        String methodName = parts[parts.length - 1];
        String returnType = parts[parts.length - 2];

        if (!isValidJavaIdentifier(methodName) || isControlKeyword(methodName)) {
            return null;
        }

        // If returnType is a modifier (e.g. "public MyClass()"), it is a constructor, not a method
        if (isModifierKeyword(returnType)) {
            return null;
        }
        if (enclosingClassName != null && !enclosingClassName.isEmpty() && methodName.equals(enclosingClassName)) {
            return null;
        }

        // Strip leading type parameter on generic methods like "<T> List<T> parse()"
        if (returnType.startsWith("<") && returnType.endsWith(">")) {
            return null;
        }

        String params = stripped.substring(openParen, closeParen + 1);
        String visibility = extractVisibility(parts);
        return new CodeSymbol(
                CodeSymbol.Kind.METHOD,
                methodName,
                methodName + params,
                returnType,
                visibility,
                lineNum
        );
    }

    private static CodeSymbol tryParseFieldDeclaration(String line, int lineNum, boolean atClassBodyLevel) {
        String stripped = stripLeadingAnnotations(line).trim();
        if (!stripped.endsWith(";")) {
            return null;
        }
        if (stripped.startsWith("return ") || stripped.startsWith("return;")
                || stripped.startsWith("throw ") || stripped.startsWith("break")
                || stripped.startsWith("continue") || stripped.startsWith("import ")
                || stripped.startsWith("package ") || stripped.startsWith("super(")
                || stripped.startsWith("this(")) {
            return null;
        }

        String withoutSemi = stripped.substring(0, stripped.length() - 1).trim();
        int eqIdx = findTopLevelEquals(withoutSemi);
        String declarationPart = (eqIdx > 0 ? withoutSemi.substring(0, eqIdx) : withoutSemi).trim();

        // The declaration part before '=' must not contain '(' or ')' or '.' (unless qualified type)
        if (declarationPart.contains("(") || declarationPart.contains(")") || declarationPart.contains("{")) {
            return null;
        }

        // If multiple comma-separated fields like "int a, b", take first declaration segment
        String collapsedDecl = collapseGenericSpaces(declarationPart);
        int commaIdx = collapsedDecl.indexOf(',');
        if (commaIdx > 0) {
            collapsedDecl = collapsedDecl.substring(0, commaIdx).trim();
        }

        String[] parts = collapsedDecl.split("\\s+");
        if (parts.length < 2) {
            return null;
        }

        String first = parts[0];
        boolean hasExplicitModifier = isModifierKeyword(first);
        if (!hasExplicitModifier && !atClassBodyLevel) {
            return null;
        }

        String fieldName = parts[parts.length - 1];
        // Handle C-style array brackets on field name: "int arr[]"
        if (fieldName.endsWith("[]")) {
            fieldName = fieldName.substring(0, fieldName.length() - 2).trim();
        }
        String fieldType = parts[parts.length - 2];

        if (!isValidJavaIdentifier(fieldName) || isControlKeyword(fieldName) || isModifierKeyword(fieldType)) {
            return null;
        }

        String visibility = extractVisibility(parts);
        return new CodeSymbol(
                CodeSymbol.Kind.FIELD,
                fieldName,
                fieldName + " : " + fieldType,
                fieldType,
                visibility,
                lineNum
        );
    }

    private static String stripLeadingAnnotations(String line) {
        String s = line.trim();
        while (s.startsWith("@")) {
            int idx = 1;
            while (idx < s.length() && (Character.isJavaIdentifierPart(s.charAt(idx)) || s.charAt(idx) == '.')) {
                idx++;
            }
            while (idx < s.length() && Character.isWhitespace(s.charAt(idx))) {
                idx++;
            }
            if (idx < s.length() && s.charAt(idx) == '(') {
                int close = findMatchingCloseParen(s, idx);
                if (close > idx) {
                    idx = close + 1;
                } else {
                    break;
                }
            }
            s = s.substring(idx).trim();
        }
        return s;
    }

    private static int findMatchingCloseParen(String text, int openIndex) {
        int depth = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = openIndex; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && (inString || inChar) && i + 1 < text.length()) {
                i++;
                continue;
            }
            if (!inChar && c == '"') {
                inString = !inString;
                continue;
            }
            if (!inString && c == '\'') {
                inChar = !inChar;
                continue;
            }
            if (inString || inChar) {
                continue;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findTopLevelEquals(String text) {
        int angleDepth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '<') {
                angleDepth++;
            } else if (c == '>' && angleDepth > 0) {
                angleDepth--;
            } else if (c == '=' && angleDepth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static String collapseGenericSpaces(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        int angleDepth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '<') {
                angleDepth++;
                sb.append(c);
            } else if (c == '>') {
                if (angleDepth > 0) angleDepth--;
                sb.append(c);
            } else if (Character.isWhitespace(c) && angleDepth > 0) {
                // Skip whitespace inside <...> so generic types stay a single token
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isModifierKeyword(String token) {
        switch (token) {
            case "public":
            case "private":
            case "protected":
            case "static":
            case "final":
            case "abstract":
            case "synchronized":
            case "volatile":
            case "transient":
            case "native":
            case "default":
            case "strictfp":
                return true;
            default:
                return false;
        }
    }

    private static boolean isControlKeyword(String token) {
        switch (token) {
            case "if":
            case "else":
            case "for":
            case "while":
            case "do":
            case "switch":
            case "case":
            case "default":
            case "try":
            case "catch":
            case "finally":
            case "return":
            case "throw":
            case "throws":
            case "break":
            case "continue":
            case "new":
            case "class":
            case "interface":
            case "enum":
            case "extends":
            case "implements":
            case "package":
            case "import":
            case "super":
            case "this":
            case "void":
                return true;
            default:
                return false;
        }
    }

    private static String extractVisibility(String[] tokens) {
        for (String t : tokens) {
            if ("public".equals(t) || "private".equals(t) || "protected".equals(t)) {
                return t;
            }
        }
        return "package";
    }

    private static boolean isValidJavaIdentifier(String text) {
        if (text == null || text.isEmpty() || !Character.isJavaIdentifierStart(text.charAt(0))) {
            return false;
        }
        for (int i = 1; i < text.length(); i++) {
            if (!Character.isJavaIdentifierPart(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
