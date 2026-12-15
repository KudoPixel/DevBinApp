package com.example.core.completion;

import com.example.core.analyzer.CodeSymbol;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynamic Java & Android code-completion engine.
 *
 * Combines:
 * 1. Real-time JVM/Android SDK reflection ({@link RuntimeClassIntrospector})
 * 2. Pure-Java bytecode (.class / .jar / .aar) symbol extraction ({@link BytecodeClassFileExtractor})
 * 3. Multi-file project AST symbol & member indexing ({@link LibrarySymbolIndexModule})
 * 4. Local scope variable/parameter/field & superclass inheritance resolution
 * 5. Chained receiver expression type inference (e.g. {@code System.out.}, {@code sb.append("x").}, {@code getIntent().})
 */
public final class JavaCompletionEngine {

    private static final int MAX_SUGGESTIONS = 80;

    private static final Pattern PACKAGE_PATTERN = Pattern.compile(
            "(?m)^\\s*package\\s+([a-zA-Z_][a-zA-Z0-9_.]*)\\s*;"
    );
    private static final Pattern IMPORT_PATTERN = Pattern.compile(
            "(?m)^\\s*import\\s+(?:static\\s+)?([a-zA-Z_][a-zA-Z0-9_.*]*)\\s*;"
    );
    private static final Pattern CLASS_HEADER_PATTERN = Pattern.compile(
            "\\b(?:class|interface|enum)\\s+([A-Za-z_][A-Za-z0-9_]*)(?:\\s*<[^>]+>)?(?:\\s+extends\\s+([A-Za-z_][A-Za-z0-9_.]*)(?:\\s*<[^>]+>)?)?"
    );
    private static final Pattern VAR_DECL_PATTERN = Pattern.compile(
            "\\b([A-Za-z_][A-Za-z0-9_.]*)(?:\\s*<[^>;={]+>)?(?:\\s*\\[\\])*\\s+([a-zA-Z_][a-zA-Z0-9_]*)\\s*(?:=|,|;|\\)|:|\\r?\\n)"
    );
    private static final Pattern NEW_ASSIGN_PATTERN = Pattern.compile(
            "(?:\\b[A-Za-z_][A-Za-z0-9_.]*(?:\\s*<[^>;={]+>)?\\s+)?\\b([a-zA-Z_][a-zA-Z0-9_]*)\\s*=\\s*new\\s+([A-Za-z_][A-Za-z0-9_.]*)"
    );

    private static final List<CompletionCandidate> SNIPPET_AND_KEYWORD_CATALOG = buildSnippetAndKeywordCatalog();
    private final LibrarySymbolIndexModule librarySymbolIndexer = new LibrarySymbolIndexModule();

    public static final class PrefixContext {
        private final String prefix;
        private final String receiver;
        private final int tokenStartIndex;

        public PrefixContext(String prefix, String receiver, int tokenStartIndex) {
            this.prefix = prefix;
            this.receiver = receiver;
            this.tokenStartIndex = tokenStartIndex;
        }

        public String getPrefix() {
            return prefix;
        }

        public String getReceiver() {
            return receiver;
        }

        public int getTokenStartIndex() {
            return tokenStartIndex;
        }
    }

    private static final class SourceContext {
        final String packageName;
        final String primaryClassName;
        final String superClassName;
        final Map<String, String> importedTypes;
        final Map<String, String> variableTypes;
        final Map<String, String> localVariablesInScope;
        final Map<String, String> methodReturnTypes;

        SourceContext(
                String packageName,
                String primaryClassName,
                String superClassName,
                Map<String, String> importedTypes,
                Map<String, String> variableTypes,
                Map<String, String> localVariablesInScope,
                Map<String, String> methodReturnTypes
        ) {
            this.packageName = packageName;
            this.primaryClassName = primaryClassName;
            this.superClassName = superClassName;
            this.importedTypes = importedTypes;
            this.variableTypes = variableTypes;
            this.localVariablesInScope = localVariablesInScope;
            this.methodReturnTypes = methodReturnTypes;
        }
    }

    public LibrarySymbolIndexModule getLibrarySymbolIndexer() {
        return librarySymbolIndexer;
    }

    /** A cursor inside a comment or literal must not trigger identifier completion. */
    public static boolean isCodePosition(CharSequence source, int cursorOffset) {
        if (source == null) return true;
        int end = Math.max(0, Math.min(source.length(), cursorOffset));
        char quote = 0;
        boolean lineComment = false, blockComment = false, textBlock = false;
        for (int i = 0; i < end; i++) {
            char c = source.charAt(i);
            char next = i + 1 < end ? source.charAt(i + 1) : 0;
            if (lineComment) { if (c == '\n' || c == '\r') lineComment = false; continue; }
            if (blockComment) { if (c == '*' && next == '/') { blockComment = false; i++; } continue; }
            if (quote != 0) {
                if (c == '\\') { i++; continue; }
                if (textBlock) {
                    if (c == '"' && next == '"' && i + 2 < end && source.charAt(i + 2) == '"') {
                        quote = 0; textBlock = false; i += 2;
                    }
                } else if (c == quote || c == '\n' || c == '\r') quote = 0;
                continue;
            }
            if (c == '/' && next == '/') { lineComment = true; i++; }
            else if (c == '/' && next == '*') { blockComment = true; i++; }
            else if (c == '"' || c == '\'') {
                quote = c;
                if (c == '"' && next == '"' && i + 2 < end && source.charAt(i + 2) == '"') {
                    textBlock = true; i += 2;
                }
            }
        }
        return quote == 0 && !lineComment && !blockComment;
    }

    public PrefixContext extractPrefix(CharSequence text, int cursorOffset) {
        if (text == null || text.length() == 0) {
            return new PrefixContext("", "", 0);
        }
        int safeCursor = Math.max(0, Math.min(cursorOffset, text.length()));
        int start = safeCursor;
        while (start > 0 && Character.isJavaIdentifierPart(text.charAt(start - 1))) {
            start--;
        }
        String prefix = text.subSequence(start, safeCursor).toString();

        String receiver = "";
        int dotPos = start - 1;
        while (dotPos >= 0 && (text.charAt(dotPos) == ' ' || text.charAt(dotPos) == '\t')) {
            dotPos--;
        }
        if (dotPos >= 0 && text.charAt(dotPos) == '.') {
            receiver = extractReceiverExpressionBeforeDot(text, dotPos);
        }
        return new PrefixContext(prefix, receiver, start);
    }

    private static String extractReceiverExpressionBeforeDot(CharSequence text, int dotIndex) {
        int end = dotIndex;
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (end <= 0) {
            return "";
        }

        int pos = end;
        int parenDepth = 0;
        int bracketDepth = 0;
        boolean inString = false;

        while (pos > 0) {
            char c = text.charAt(pos - 1);
            if (inString) {
                if (c == '"' && (pos < 2 || text.charAt(pos - 2) != '\\')) {
                    inString = false;
                }
                pos--;
                continue;
            }
            if (c == '"') {
                inString = true;
                pos--;
                continue;
            }
            if (c == ')') {
                parenDepth++;
                pos--;
                continue;
            }
            if (c == '(') {
                if (parenDepth > 0) {
                    parenDepth--;
                    pos--;
                    continue;
                } else {
                    break;
                }
            }
            if (c == ']') {
                bracketDepth++;
                pos--;
                continue;
            }
            if (c == '[') {
                if (bracketDepth > 0) {
                    bracketDepth--;
                    pos--;
                    continue;
                } else {
                    break;
                }
            }
            if (parenDepth > 0 || bracketDepth > 0) {
                pos--;
                continue;
            }
            if (Character.isJavaIdentifierPart(c) || c == '.') {
                pos--;
                continue;
            }
            break;
        }

        // Check if preceded by "new "
        int beforeToken = pos;
        while (beforeToken > 0 && (text.charAt(beforeToken - 1) == ' ' || text.charAt(beforeToken - 1) == '\t')) {
            beforeToken--;
        }
        if (beforeToken >= 3 && text.subSequence(beforeToken - 3, beforeToken).toString().equals("new")) {
            if (beforeToken == 3 || !Character.isJavaIdentifierPart(text.charAt(beforeToken - 4))) {
                pos = beforeToken - 3;
            }
        }

        return text.subSequence(pos, end).toString().trim();
    }

    public List<CompletionCandidate> suggest(
            CharSequence source,
            int cursorOffset,
            List<CodeSymbol> documentSymbols,
            boolean forceShowAll
    ) {
        return suggest(source, cursorOffset, documentSymbols, null, Collections.emptySet(), forceShowAll);
    }

    public List<CompletionCandidate> suggest(
            CharSequence source,
            int cursorOffset,
            List<CodeSymbol> documentSymbols,
            File projectRootDir,
            Set<String> enabledDependencyKeys,
            boolean forceShowAll
    ) {
        if (!isCodePosition(source, cursorOffset)) return Collections.emptyList();
        PrefixContext ctx = extractPrefix(source, cursorOffset);
        String prefix = ctx.getPrefix();
        String receiver = ctx.getReceiver();

        if (!forceShowAll && prefix.isEmpty() && receiver.isEmpty()) {
            return Collections.emptyList();
        }

        if (source != null && source.length() > 0) {
            librarySymbolIndexer.updateInMemorySource("__active_buffer__", source.toString());
        }

        String lowerPrefix = prefix.toLowerCase(Locale.US);
        SourceContext sourceCtx = parseSourceContext(source, cursorOffset, documentSymbols);
        List<CompletionCandidate> matches = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        // Mode A: Member access after '.' (receiver is non-empty)
        if (!receiver.isEmpty()) {
            addReceiverMemberSuggestions(
                    receiver,
                    lowerPrefix,
                    sourceCtx,
                    documentSymbols,
                    projectRootDir,
                    enabledDependencyKeys,
                    matches,
                    seenKeys
            );
            Collections.sort(matches);
            if (matches.size() > MAX_SUGGESTIONS) {
                return new ArrayList<>(matches.subList(0, MAX_SUGGESTIONS));
            }
            return matches;
        }

        // Mode B: Unqualified completion (local variables, class members, inherited members, project/library/SDK types, snippets, keywords)

        // 1. Local variables & method parameters in current scope
        for (Map.Entry<String, String> localEntry : sourceCtx.localVariablesInScope.entrySet()) {
            String varName = localEntry.getKey();
            String varType = localEntry.getValue();
            if (varName.equals(prefix) && prefix.length() <= 2) {
                continue;
            }
            int score = computeMatchScore(varName, lowerPrefix, 155);
            if (score > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                String key = "VAR:" + varName;
                if (seenKeys.add(key)) {
                    matches.add(new CompletionCandidate(
                            varName,
                            varName,
                            varType + " " + varName + " (local)",
                            varType,
                            SuggestionKind.FIELD,
                            0,
                            score
                    ));
                }
            }
        }

        // 2. Document-local symbols (methods, fields, classes in current file)
        if (documentSymbols != null) {
            for (CodeSymbol sym : documentSymbols) {
                if (sym.getKind() == CodeSymbol.Kind.PACKAGE || sym.getKind() == CodeSymbol.Kind.IMPORT) {
                    continue;
                }
                String name = sym.getName();
                int matchScore = computeMatchScore(name, lowerPrefix, 145);
                if (matchScore > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                    SuggestionKind sKind = mapSymbolKind(sym.getKind());
                    boolean hasParams = sym.getKind() == CodeSymbol.Kind.METHOD
                            && sym.getSignature() != null
                            && !sym.getSignature().contains("()");
                    String insert = sym.getKind() == CodeSymbol.Kind.METHOD ? name + "()" : name;
                    int backOffset = hasParams ? 1 : 0;
                    String dedupKey = sKind.name() + ":" + sym.getSignature();
                    if (seenKeys.add(dedupKey)) {
                        matches.add(new CompletionCandidate(
                                name,
                                insert,
                                sym.getSignature(),
                                sym.getReturnOrFieldType(),
                                sKind,
                                backOffset,
                                matchScore
                        ));
                    }
                }
            }
        }

        // 3. Inherited methods/fields from superclass (e.g. Activity -> findViewById, getIntent, setContentView, etc.)
        if (!sourceCtx.superClassName.isEmpty()) {
            List<CompletionCandidate> superMembers = librarySymbolIndexer.getReceiverMembersForType(
                    sourceCtx.superClassName,
                    projectRootDir,
                    enabledDependencyKeys,
                    sourceCtx.importedTypes
            );
            for (CompletionCandidate member : superMembers) {
                int score = computeMatchScore(member.getLabel(), lowerPrefix, 132);
                if (score > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                    String dedupKey = member.getKind().name() + ":" + member.getDetailSignature();
                    if (seenKeys.add(dedupKey)) {
                        matches.add(new CompletionCandidate(
                                member.getLabel(),
                                member.getInsertText(),
                                member.getDetailSignature(),
                                member.getTypeBadge(),
                                member.getKind(),
                                member.getCursorOffsetFromEnd(),
                                score
                        ));
                    }
                }
            }
        }

        // 4. Scanned Gradle Libraries, JARs/AARs in app/libs, and Project Java Classes
        List<CompletionCandidate> librarySymbols = librarySymbolIndexer.scanAvailableLibrarySymbols(
                projectRootDir,
                enabledDependencyKeys
        );
        for (CompletionCandidate libItem : librarySymbols) {
            int score = computeMatchScore(libItem.getLabel(), lowerPrefix, libItem.getScore());
            if (score > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                String dedupKey = "TYPE:" + libItem.getLabel() + ":" + libItem.getRequiredImportFqcn();
                if (seenKeys.add(dedupKey)) {
                    matches.add(new CompletionCandidate(
                            libItem.getLabel(),
                            libItem.getInsertText(),
                            libItem.getDetailSignature(),
                            libItem.getTypeBadge(),
                            libItem.getKind(),
                            libItem.getCursorOffsetFromEnd(),
                            score,
                            libItem.getRequiredImportFqcn()
                    ));
                }
            }
        }

        // 5. Dynamic Runtime Java & Android SDK Classes
        List<CompletionCandidate> runtimeClasses = RuntimeClassIntrospector.getInstance().getDiscoverableClassCandidates();
        for (CompletionCandidate sdkClass : runtimeClasses) {
            int score = computeMatchScore(sdkClass.getLabel(), lowerPrefix, sdkClass.getScore());
            if (score > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                String dedupKey = "TYPE:" + sdkClass.getLabel() + ":" + sdkClass.getRequiredImportFqcn();
                if (seenKeys.add(dedupKey)) {
                    matches.add(new CompletionCandidate(
                            sdkClass.getLabel(),
                            sdkClass.getInsertText(),
                            sdkClass.getDetailSignature(),
                            sdkClass.getTypeBadge(),
                            sdkClass.getKind(),
                            sdkClass.getCursorOffsetFromEnd(),
                            score,
                            sdkClass.getRequiredImportFqcn()
                    ));
                }
            }
        }

        // 6. Snippets & Java Keywords
        for (CompletionCandidate item : SNIPPET_AND_KEYWORD_CATALOG) {
            int score = computeMatchScore(item.getLabel(), lowerPrefix, item.getScore());
            if (score > 0 || (forceShowAll && lowerPrefix.isEmpty())) {
                String dedupKey = item.getKind().name() + ":" + item.getLabel();
                if (seenKeys.add(dedupKey)) {
                    matches.add(new CompletionCandidate(
                            item.getLabel(),
                            item.getInsertText(),
                            item.getDetailSignature(),
                            item.getTypeBadge(),
                            item.getKind(),
                            item.getCursorOffsetFromEnd(),
                            score,
                            item.getRequiredImportFqcn()
                    ));
                }
            }
        }

        Collections.sort(matches);
        if (matches.size() > MAX_SUGGESTIONS) {
            return new ArrayList<>(matches.subList(0, MAX_SUGGESTIONS));
        }
        return matches;
    }

    /** Resolve the exact method at a call site using the existing classpath and receiver resolver. */
    public JavaSignatureHelpEngine.Help signatureHelp(CharSequence source, int cursorOffset,
            List<CodeSymbol> documentSymbols, File projectRootDir, Set<String> enabledDependencyKeys) {
        JavaSignatureHelpEngine engine = new JavaSignatureHelpEngine();
        JavaSignatureHelpEngine.Call call = engine.findCall(source, cursorOffset);
        if (call == null) return null;
        // Don't show call help inside a method's own declaration.
        int callLine = 1;
        for (int i=0; i<call.nameEnd; i++) if (source.charAt(i)=='\n') callLine++;
        if (documentSymbols != null) for (CodeSymbol symbol : documentSymbols) {
            if (symbol.getKind() == CodeSymbol.Kind.METHOD && symbol.getName().equals(call.name)
                    && symbol.getLineNumber() == callLine) {
                int start = call.nameEnd - call.name.length();
                int before = start;
                while (before > 0 && Character.isWhitespace(source.charAt(before-1))) before--;
                String returnType = symbol.getReturnOrFieldType();
                int typeStart = before - returnType.length();
                if (before < start && typeStart >= 0 && !returnType.isEmpty()
                        && source.subSequence(typeStart,before).toString().equals(returnType)
                        && (typeStart == 0 || !Character.isJavaIdentifierPart(source.charAt(typeStart-1)))) return null;
            }
        }
        PrefixContext prefix = extractPrefix(source, call.nameEnd);
        SourceContext context = parseSourceContext(source, call.nameEnd, documentSymbols);
        List<CompletionCandidate> matches = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String receiver = prefix.getReceiver().isEmpty() ? "this" : prefix.getReceiver();
        addReceiverMemberSuggestions(receiver, call.name.toLowerCase(Locale.US), context,
                documentSymbols, projectRootDir, enabledDependencyKeys, matches, seen);
        String type = ("this".equals(receiver) || "super".equals(receiver))
                ? context.superClassName : resolveReceiverExpressionType(receiver, context, projectRootDir, enabledDependencyKeys);
        if (!type.isEmpty()) {
            String fqcn = librarySymbolIndexer.resolveClassFqcn(type, projectRootDir, enabledDependencyKeys,
                    context.importedTypes, context.packageName);
            matches.addAll(librarySymbolIndexer.getSdkMethodSignatures(fqcn, projectRootDir));
        }
        return engine.fromCandidates(call, matches);
    }

    private void addReceiverMemberSuggestions(
            String receiver,
            String lowerPrefix,
            SourceContext sourceCtx,
            List<CodeSymbol> documentSymbols,
            File projectRootDir,
            Set<String> enabledDependencyKeys,
            List<CompletionCandidate> out,
            Set<String> seenKeys
    ) {
        List<CompletionCandidate> rawMembers = new ArrayList<>();

        // Handle "this" and "super"
        if ("this".equals(receiver)) {
            if (documentSymbols != null) {
                for (CodeSymbol sym : documentSymbols) {
                    if (sym.getKind() == CodeSymbol.Kind.METHOD || sym.getKind() == CodeSymbol.Kind.FIELD) {
                        SuggestionKind sKind = mapSymbolKind(sym.getKind());
                        boolean hasParams = sym.getKind() == CodeSymbol.Kind.METHOD
                                && sym.getSignature() != null
                                && !sym.getSignature().contains("()");
                        rawMembers.add(new CompletionCandidate(
                                sym.getName(),
                                sym.getKind() == CodeSymbol.Kind.METHOD ? sym.getName() + "()" : sym.getName(),
                                sym.getSignature(),
                                sym.getReturnOrFieldType(),
                                sKind,
                                hasParams ? 1 : 0,
                                195
                        ));
                    }
                }
            }
            if (!sourceCtx.superClassName.isEmpty()) {
                rawMembers.addAll(librarySymbolIndexer.getReceiverMembersForType(
                        sourceCtx.superClassName,
                        projectRootDir,
                        enabledDependencyKeys,
                        sourceCtx.importedTypes
                ));
            }
        } else if ("super".equals(receiver)) {
            String targetSuper = sourceCtx.superClassName.isEmpty() ? "java.lang.Object" : sourceCtx.superClassName;
            rawMembers.addAll(librarySymbolIndexer.getReceiverMembersForType(
                    targetSuper,
                    projectRootDir,
                    enabledDependencyKeys,
                    sourceCtx.importedTypes
            ));
        } else {
            // Resolve receiver expression type (supports variables, fields, static types, and chained calls like System.out)
            String resolvedType = resolveReceiverExpressionType(
                    receiver,
                    sourceCtx,
                    projectRootDir,
                    enabledDependencyKeys
            );



            if (!resolvedType.isEmpty()) {
                rawMembers.addAll(librarySymbolIndexer.getReceiverMembersForType(
                        resolvedType,
                        projectRootDir,
                        enabledDependencyKeys,
                        sourceCtx.importedTypes
                ));
            }
            if (!resolvedType.equals(receiver)) {
                rawMembers.addAll(librarySymbolIndexer.getReceiverMembersForType(
                        receiver,
                        projectRootDir,
                        enabledDependencyKeys,
                        sourceCtx.importedTypes
                ));
            }
        }

        // Check if receiver is a package prefix (e.g., "import okhttp3." or "com.google.gson.")
        if (rawMembers.isEmpty() && receiver.length() >= 2) {
            String pkgPrefix = receiver + ".";
            List<CompletionCandidate> libClasses = librarySymbolIndexer.scanAvailableLibrarySymbols(
                    projectRootDir,
                    enabledDependencyKeys
            );
            for (CompletionCandidate c : libClasses) {
                String fqcn = c.getRequiredImportFqcn();
                if (fqcn != null && fqcn.startsWith(pkgPrefix)) {
                    rawMembers.add(new CompletionCandidate(
                            c.getLabel(),
                            c.getLabel(),
                            c.getDetailSignature(),
                            c.getTypeBadge(),
                            c.getKind(),
                            0,
                            192
                    ));
                }
            }
            List<CompletionCandidate> sdkClasses = RuntimeClassIntrospector.getInstance().getDiscoverableClassCandidates();
            for (CompletionCandidate c : sdkClasses) {
                String fqcn = c.getRequiredImportFqcn();
                if (fqcn != null && fqcn.startsWith(pkgPrefix)) {
                    rawMembers.add(new CompletionCandidate(
                            c.getLabel(),
                            c.getLabel(),
                            c.getDetailSignature(),
                            c.getTypeBadge(),
                            c.getKind(),
                            0,
                            184
                    ));
                }
            }
        }

        // Fallback to java.lang.Object methods if receiver is an unknown custom identifier
        if (rawMembers.isEmpty()) {
            rawMembers.addAll(RuntimeClassIntrospector.getInstance().introspectMembers(
                    "java.lang.Object",
                    sourceCtx.importedTypes,
                    false
            ));
        }

        for (CompletionCandidate c : rawMembers) {
            String dedupKey = c.getKind().name() + ":" + c.getLabel() + ":" + c.getDetailSignature();
            if (seenKeys.contains(dedupKey)) {
                continue;
            }
            int score = computeMatchScore(c.getLabel(), lowerPrefix, c.getScore());
            if (score > 0 || lowerPrefix.isEmpty()) {
                seenKeys.add(dedupKey);
                out.add(new CompletionCandidate(
                        c.getLabel(),
                        c.getInsertText(),
                        c.getDetailSignature(),
                        c.getTypeBadge(),
                        c.getKind(),
                        c.getCursorOffsetFromEnd(),
                        score,
                        c.getRequiredImportFqcn()
                ));
            }
        }
    }

    private String resolveReceiverExpressionType(
            String receiverExpr,
            SourceContext sourceCtx,
            File projectRootDir,
            Set<String> enabledDependencyKeys
    ) {
        if (receiverExpr == null || receiverExpr.isEmpty()) {
            return "";
        }
        String trimmed = receiverExpr.trim();
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return "java.lang.String";
        }
        if (trimmed.startsWith("new ")) {
            String afterNew = trimmed.substring(4).trim();
            int openParen = afterNew.indexOf('(');
            int angleIdx = afterNew.indexOf('<');
            int typeEnd = afterNew.length();
            if (openParen > 0) typeEnd = Math.min(typeEnd, openParen);
            if (angleIdx > 0) typeEnd = Math.min(typeEnd, angleIdx);
            String constructedType = afterNew.substring(0, typeEnd).trim();
            if (openParen < 0) {
                return constructedType;
            }
            // Find matching ')' for the constructor invocation
            int depth = 0;
            int closeParen = -1;
            for (int i = openParen; i < afterNew.length(); i++) {
                char c = afterNew.charAt(i);
                if (c == '(') depth++;
                else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        closeParen = i;
                        break;
                    }
                }
            }
            if (closeParen < 0 || closeParen + 1 >= afterNew.length()) {
                return constructedType;
            }
            String tailAfterCtor = afterNew.substring(closeParen + 1).trim();
            if (!tailAfterCtor.startsWith(".")) {
                return constructedType;
            }
            List<String> tailSegments = splitTopLevelDots(tailAfterCtor.substring(1));
            String currentType = constructedType;
            for (int i = 0; i < tailSegments.size() && !currentType.isEmpty(); i++) {
                currentType = resolveSingleSegmentType(
                        tailSegments.get(i),
                        currentType,
                        sourceCtx,
                        projectRootDir,
                        enabledDependencyKeys
                );
            }
            return currentType;
        }

        List<String> chainSegments = splitTopLevelDots(trimmed);
        if (chainSegments.isEmpty()) {
            return "";
        }

        // Check if entire expression is a known FQCN package.Class
        Class<?> directClass = RuntimeClassIntrospector.getInstance().resolveClass(trimmed, sourceCtx.importedTypes);
        if (directClass != null) {
            return directClass.getName();
        }

        String currentType = resolveSingleSegmentType(
                chainSegments.get(0),
                "",
                sourceCtx,
                projectRootDir,
                enabledDependencyKeys
        );
        for (int i = 1; i < chainSegments.size() && !currentType.isEmpty(); i++) {
            currentType = resolveSingleSegmentType(
                    chainSegments.get(i),
                    currentType,
                    sourceCtx,
                    projectRootDir,
                    enabledDependencyKeys
            );
        }
        return currentType;
    }

    private String resolveSingleSegmentType(
            String segment,
            String ownerType,
            SourceContext sourceCtx,
            File projectRootDir,
            Set<String> enabledDependencyKeys
    ) {
        String clean = segment.trim();
        if (clean.isEmpty()) {
            return "";
        }

        boolean isMethodCall = clean.endsWith(")");
        String memberName = clean;
        if (isMethodCall) {
            int openParen = clean.indexOf('(');
            if (openParen > 0) {
                memberName = clean.substring(0, openParen).trim();
            }
        }

        if (ownerType.isEmpty()) {
            if ("this".equals(clean)) {
                return !sourceCtx.primaryClassName.isEmpty() ? sourceCtx.primaryClassName : sourceCtx.superClassName;
            }
            if ("super".equals(clean)) {
                return sourceCtx.superClassName;
            }
            if (!isMethodCall) {
                // 1. Local variable or field
                String varType = sourceCtx.variableTypes.get(memberName);
                if (varType != null && !varType.isEmpty()) {
                    return stripGenericsAndArray(varType);
                }
                // 2. Imported type
                String importedFqcn = sourceCtx.importedTypes.get(memberName);
                if (importedFqcn != null) {
                    return importedFqcn;
                }
                // 3. Check superclass fields
                if (!sourceCtx.superClassName.isEmpty()) {
                    String inheritedFieldType = findMemberReturnType(
                            sourceCtx.superClassName,
                            memberName,
                            false,
                            sourceCtx,
                            projectRootDir,
                            enabledDependencyKeys
                    );
                    if (!inheritedFieldType.isEmpty()) {
                        return inheritedFieldType;
                    }
                }
                // 4. Static class name (uppercase or lowercase project class)
                return memberName;
            } else {
                // Unqualified method call: check current class methods first, then superclass methods
                String localRet = sourceCtx.methodReturnTypes.get(memberName);
                if (localRet != null && !localRet.isEmpty()) {
                    return stripGenericsAndArray(localRet);
                }
                if (!sourceCtx.superClassName.isEmpty()) {
                    return findMemberReturnType(
                            sourceCtx.superClassName,
                            memberName,
                            true,
                            sourceCtx,
                            projectRootDir,
                            enabledDependencyKeys
                    );
                }
            }
            return "";
        }

        return findMemberReturnType(
                ownerType,
                memberName,
                isMethodCall,
                sourceCtx,
                projectRootDir,
                enabledDependencyKeys
        );
    }

    private String findMemberReturnType(
            String ownerType,
            String memberName,
            boolean isMethod,
            SourceContext sourceCtx,
            File projectRootDir,
            Set<String> enabledDependencyKeys
    ) {
        List<CompletionCandidate> members = librarySymbolIndexer.getReceiverMembersForType(
                ownerType,
                projectRootDir,
                enabledDependencyKeys,
                sourceCtx.importedTypes
        );
        for (CompletionCandidate candidate : members) {
            if (candidate.getLabel().equals(memberName)) {
                if (isMethod && candidate.getKind() == SuggestionKind.METHOD) {
                    return stripGenericsAndArray(candidate.getTypeBadge());
                }
                if (!isMethod && candidate.getKind() == SuggestionKind.FIELD) {
                    return stripGenericsAndArray(candidate.getTypeBadge());
                }
            }
        }
        for (CompletionCandidate candidate : members) {
            if (candidate.getLabel().equals(memberName)) {
                return stripGenericsAndArray(candidate.getTypeBadge());
            }
        }
        return "";
    }

    private static List<String> splitTopLevelDots(String expr) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int lastStart = 0;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '(' || c == '[' || c == '<') {
                depth++;
            } else if (c == ')' || c == ']' || c == '>') {
                if (depth > 0) depth--;
            } else if (c == '.' && depth == 0) {
                String seg = expr.substring(lastStart, i).trim();
                if (!seg.isEmpty()) {
                    parts.add(seg);
                }
                lastStart = i + 1;
            }
        }
        String tail = expr.substring(lastStart).trim();
        if (!tail.isEmpty()) {
            parts.add(tail);
        }
        return parts;
    }

    private static SourceContext parseSourceContext(
            CharSequence source,
            int cursorOffset,
            List<CodeSymbol> documentSymbols
    ) {
        if (source == null || source.length() == 0) {
            return new SourceContext(
                    "",
                    "",
                    "",
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    Collections.emptyMap()
            );
        }
        String text = source.toString();
        int textLen = text.length();
        String headerSlice = textLen > 24576 ? text.substring(0, 24576) : text;

        String packageName = "";
        Matcher pkgMatcher = PACKAGE_PATTERN.matcher(headerSlice);
        if (pkgMatcher.find()) {
            packageName = pkgMatcher.group(1);
        }

        Map<String, String> importedTypes = new HashMap<>();
        Matcher impMatcher = IMPORT_PATTERN.matcher(headerSlice);
        while (impMatcher.find()) {
            String fqcn = impMatcher.group(1);
            if (!fqcn.endsWith(".*")) {
                int lastDot = fqcn.lastIndexOf('.');
                if (lastDot > 0 && lastDot < fqcn.length() - 1) {
                    importedTypes.put(fqcn.substring(lastDot + 1), fqcn);
                }
            }
        }

        String primaryClassName = "";
        String superClassName = "";
        Matcher clsMatcher = CLASS_HEADER_PATTERN.matcher(headerSlice);
        if (clsMatcher.find()) {
            primaryClassName = clsMatcher.group(1) != null ? clsMatcher.group(1) : "";
            superClassName = clsMatcher.group(2) != null ? clsMatcher.group(2) : "";
        }

        Map<String, String> allVars = new LinkedHashMap<>();
        Map<String, String> methodReturnTypes = new HashMap<>();

        if (documentSymbols != null) {
            for (CodeSymbol sym : documentSymbols) {
                if (sym.getKind() == CodeSymbol.Kind.FIELD) {
                    allVars.put(sym.getName(), stripGenericsAndArray(sym.getReturnOrFieldType()));
                } else if (sym.getKind() == CodeSymbol.Kind.METHOD) {
                    methodReturnTypes.put(sym.getName(), stripGenericsAndArray(sym.getReturnOrFieldType()));
                } else if (sym.getKind() == CodeSymbol.Kind.IMPORT && sym.getSignature() != null) {
                    String imp = sym.getSignature();
                    if (!imp.endsWith(".*") && !sym.getName().isEmpty()) {
                        importedTypes.putIfAbsent(sym.getName(), imp);
                    }
                }
            }
        }

        // Scan variable & parameter declarations in the enclosing method and a bounded window around cursorOffset
        int safeCursor = Math.max(0, Math.min(cursorOffset, textLen));
        int windowStart = Math.max(0, safeCursor - 16384);
        int windowEnd = Math.min(textLen, safeCursor + 4096);
        String prefixWindow = text.substring(windowStart, safeCursor);

        int enclosingMethodStartInWindow = findEnclosingMethodStart(prefixWindow);
        String activeScopeSlice = enclosingMethodStartInWindow >= 0
                ? prefixWindow.substring(enclosingMethodStartInWindow)
                : prefixWindow;
        int absoluteEnclosingMethodStart = windowStart + Math.max(0, enclosingMethodStartInWindow);

        Map<String, String> localScopeVars = new LinkedHashMap<>();
        Matcher scopeVarMatcher = VAR_DECL_PATTERN.matcher(activeScopeSlice);
        while (scopeVarMatcher.find()) {
            String rawType = scopeVarMatcher.group(1);
            String varName = scopeVarMatcher.group(2);
            if (!isReservedKeyword(rawType) && !isReservedKeyword(varName) && !"var".equals(rawType)) {
                String cleanType = stripGenericsAndArray(rawType);
                localScopeVars.put(varName, cleanType);
                allVars.put(varName, cleanType);
            }
        }

        String localizedWindow = text.substring(windowStart, windowEnd);
        Matcher fileVarMatcher = VAR_DECL_PATTERN.matcher(localizedWindow);
        while (fileVarMatcher.find()) {
            String rawType = fileVarMatcher.group(1);
            String varName = fileVarMatcher.group(2);
            if (!isReservedKeyword(rawType) && !isReservedKeyword(varName) && !"var".equals(rawType)) {
                allVars.putIfAbsent(varName, stripGenericsAndArray(rawType));
            }
        }

        Matcher newAssignMatcher = NEW_ASSIGN_PATTERN.matcher(localizedWindow);
        while (newAssignMatcher.find()) {
            String varName = newAssignMatcher.group(1);
            String constructedType = newAssignMatcher.group(2);
            if (varName != null && constructedType != null
                    && !isReservedKeyword(varName) && !isReservedKeyword(constructedType)) {
                String cleanType = stripGenericsAndArray(constructedType);
                String existingType = allVars.get(varName);
                if (existingType == null
                        || existingType.isEmpty()
                        || "var".equals(existingType)
                        || "Object".equals(existingType)) {
                    allVars.put(varName, cleanType);
                    int matchAbsOffset = windowStart + newAssignMatcher.start();
                    if (matchAbsOffset >= absoluteEnclosingMethodStart && matchAbsOffset <= safeCursor) {
                        localScopeVars.put(varName, cleanType);
                    }
                }
            }
        }

        return new SourceContext(
                packageName,
                primaryClassName,
                superClassName,
                importedTypes,
                allVars,
                localScopeVars,
                methodReturnTypes
        );
    }

    private static int findEnclosingMethodStart(String textBeforeCursor) {
        // Walk backwards tracking brace depth; when 1 unmatched '{' is crossed, walk back to the method signature '('
        int depth = 0;
        for (int i = textBeforeCursor.length() - 1; i >= 0; i--) {
            char c = textBeforeCursor.charAt(i);
            if (c == '}') {
                depth++;
            } else if (c == '{') {
                if (depth > 0) {
                    depth--;
                } else {
                    // Found opening brace of enclosing block/method; include preceding signature line
                    int lineStart = textBeforeCursor.lastIndexOf('\n', Math.max(0, i - 120));
                    return Math.max(0, lineStart);
                }
            }
        }
        return 0;
    }

    private static boolean isReservedKeyword(String word) {
        switch (word) {
            case "return":
            case "new":
            case "case":
            case "throw":
            case "throws":
            case "else":
            case "if":
            case "for":
            case "while":
            case "do":
            case "switch":
            case "default":
            case "break":
            case "continue":
            case "goto":
            case "assert":
            case "try":
            case "catch":
            case "finally":
            case "class":
            case "interface":
            case "enum":
            case "extends":
            case "implements":
            case "package":
            case "import":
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
            case "instanceof":
            case "void":
            case "this":
            case "super":
            case "true":
            case "false":
            case "null":
                return true;
            default:
                return false;
        }
    }

    private static String stripGenericsAndArray(String rawType) {
        if (rawType == null) {
            return "";
        }
        String t = rawType.trim();
        int lt = t.indexOf('<');
        if (lt > 0) {
            t = t.substring(0, lt).trim();
        }
        if (t.endsWith("[]")) {
            t = t.substring(0, t.length() - 2).trim();
        }
        return t;
    }

    private static int computeMatchScore(String candidate, String lowerPrefix, int basePriority) {
        if (lowerPrefix.isEmpty()) {
            return basePriority;
        }
        if (candidate == null || candidate.isEmpty()) {
            return 0;
        }
        String lowerCandidate = candidate.toLowerCase(Locale.US);
        if (lowerCandidate.equals(lowerPrefix)) {
            return basePriority + 120;
        }
        if (candidate.startsWith(lowerPrefix)) {
            return basePriority + 85;
        }
        if (lowerCandidate.startsWith(lowerPrefix)) {
            return basePriority + 70;
        }
        if (matchesCamelHumps(candidate, lowerPrefix)) {
            return basePriority + 50;
        }
        int idx = lowerCandidate.indexOf(lowerPrefix);
        if (idx >= 0) {
            return Math.max(10, basePriority + 25 - Math.min(idx, 15));
        }
        return 0;
    }

    private static boolean matchesCamelHumps(String candidate, String lowerPrefix) {
        if (lowerPrefix.length() < 2 || candidate.length() < lowerPrefix.length()) {
            return false;
        }
        int pIdx = 0;
        for (int i = 0; i < candidate.length() && pIdx < lowerPrefix.length(); i++) {
            char c = candidate.charAt(i);
            char p = lowerPrefix.charAt(pIdx);
            if (i == 0 && Character.toLowerCase(c) == p) {
                pIdx++;
            } else if (Character.isUpperCase(c) && Character.toLowerCase(c) == p) {
                pIdx++;
            } else if (pIdx > 0 && Character.toLowerCase(c) == p && i > 0 && Character.toLowerCase(candidate.charAt(i - 1)) == lowerPrefix.charAt(pIdx - 1)) {
                pIdx++;
            }
        }
        return pIdx == lowerPrefix.length();
    }

    private static SuggestionKind mapSymbolKind(CodeSymbol.Kind kind) {
        switch (kind) {
            case METHOD:
                return SuggestionKind.METHOD;
            case FIELD:
                return SuggestionKind.FIELD;
            default:
                return SuggestionKind.CLASS_TYPE;
        }
    }

    private static List<CompletionCandidate> buildSnippetAndKeywordCatalog() {
        List<CompletionCandidate> list = new ArrayList<>();
        // Snippets
        list.add(new CompletionCandidate("psvm", "public static void main(String[] args) {\n    \n}", "main method template", "snippet", SuggestionKind.SNIPPET, 2, 115));
        list.add(new CompletionCandidate("sout", "System.out.println(\"\");", "Print string to standard out", "snippet", SuggestionKind.SNIPPET, 3, 114));
        list.add(new CompletionCandidate("fori", "for (int i = 0; i < count; i++) {\n    \n}", "Indexed for-loop template", "snippet", SuggestionKind.SNIPPET, 2, 112));
        list.add(new CompletionCandidate("foreach", "for (Object item : collection) {\n    \n}", "Enhanced for-each loop template", "snippet", SuggestionKind.SNIPPET, 2, 111));
        list.add(new CompletionCandidate("tryc", "try {\n    \n} catch (Exception e) {\n    e.printStackTrace();\n}", "Try-catch block template", "snippet", SuggestionKind.SNIPPET, 46, 110));
        list.add(new CompletionCandidate("toast", "Toast.makeText(this, \"\", Toast.LENGTH_SHORT).show();", "Show Android Toast message", "snippet", SuggestionKind.SNIPPET, 27, 114, "android.widget.Toast"));
        list.add(new CompletionCandidate("logd", "Log.d(\"DevBin\", \"\");", "Log debug message", "snippet", SuggestionKind.SNIPPET, 3, 113, "android.util.Log"));

        // Common Java keywords
        String[] keywords = {
                "public", "private", "protected", "class", "interface", "enum", "extends",
                "implements", "static", "final", "abstract", "native", "synchronized", "volatile",
                "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break",
                "continue", "try", "catch", "finally", "throw", "throws", "new", "this", "super",
                "instanceof", "boolean", "byte", "short", "char", "int", "long", "double", "float",
                "void", "true", "false", "null", "import", "package"
        };
        for (String kw : keywords) {
            list.add(new CompletionCandidate(kw, kw + " ", "Java keyword", "keyword", SuggestionKind.KEYWORD, 0, 90));
        }

        list.add(new CompletionCandidate("@Override", "@Override\n", "java.lang.Override", "annotation", SuggestionKind.KEYWORD, 0, 106));

        return Collections.unmodifiableList(list);
    }
}

