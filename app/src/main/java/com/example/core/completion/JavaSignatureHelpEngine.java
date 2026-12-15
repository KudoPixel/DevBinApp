package com.example.core.completion;

import java.util.*;

/** Lightweight, tolerant call-site parser. The Java completion engine supplies real method symbols. */
public final class JavaSignatureHelpEngine {
    private static final Set<String> NON_CALLS = new HashSet<>(Arrays.asList(
            "if", "for", "while", "switch", "catch", "synchronized", "try", "return",
            "throw", "assert", "new", "this", "super", "do", "else"));

    public static final class Call {
        public final String name;
        public final int nameEnd, openOffset, activeParameter;
        private Call(String name, int nameEnd, int openOffset, int activeParameter) {
            this.name = name; this.nameEnd = nameEnd; this.openOffset = openOffset;
            this.activeParameter = activeParameter;
        }
    }

    private static final class Frame {
        final char delimiter;
        final int offset, nameEnd;
        final String name;
        int commas;
        Frame(char delimiter, int offset, int nameEnd, String name) {
            this.delimiter = delimiter; this.offset = offset; this.nameEnd = nameEnd; this.name = name;
        }
    }

    /** Innermost open call; commas in strings, comments, grouped expressions and nested calls are ignored. */
    public Call findCall(CharSequence source, int cursor) {
        if (source == null) return null;
        int end = Math.max(0, Math.min(cursor, source.length()));
        Deque<Frame> stack = new ArrayDeque<>();
        char quote = 0;
        boolean lineComment = false, blockComment = false, textBlock = false;
        for (int i = 0; i < end; i++) {
            char c = source.charAt(i), next = i + 1 < end ? source.charAt(i+1) : 0;
            if (lineComment) { if (c == '\n' || c == '\r') lineComment = false; continue; }
            if (blockComment) { if (c == '*' && next == '/') { blockComment = false; i++; } continue; }
            if (quote != 0) {
                if (c == '\\') { i++; continue; }
                if (textBlock) {
                    if (c == '"' && next == '"' && i+2 < end && source.charAt(i+2)=='"') {
                        quote = 0; textBlock = false; i += 2;
                    }
                } else if (c == quote) quote = 0;
                continue;
            }
            if (c == '/' && next == '/') { lineComment = true; i++; continue; }
            if (c == '/' && next == '*') { blockComment = true; i++; continue; }
            if (c == '"' || c == '\'') {
                quote = c;
                if (c == '"' && next == '"' && i+2 < end && source.charAt(i+2)=='"') { textBlock=true; i+=2; }
                continue;
            }
            if (c == '<' && looksLikeTypeArguments(source, i)) {
                stack.push(new Frame('<',i,i,""));
            } else if (c == '>' && !stack.isEmpty() && stack.peek().delimiter == '<') {
                stack.pop();
            } else if (c == '(' || c == '[' || c == '{') {
                int nameEnd = i;
                while (nameEnd > 0 && Character.isWhitespace(source.charAt(nameEnd-1))) nameEnd--;
                int start = nameEnd;
                while (start > 0 && Character.isJavaIdentifierPart(source.charAt(start-1))) start--;
                String name = c == '(' && start < nameEnd && Character.isJavaIdentifierStart(source.charAt(start))
                        ? source.subSequence(start, nameEnd).toString() : "";
                if (NON_CALLS.contains(name)) name = "";
                // Explicit constructor invocation is not an ordinary method call.
                int before = start;
                while (before > 0 && Character.isWhitespace(source.charAt(before-1))) before--;
                if (before >= 3 && source.subSequence(before-3,before).toString().equals("new")
                        && (before == 3 || !Character.isJavaIdentifierPart(source.charAt(before-4)))) name = "";
                stack.push(new Frame(c,i,nameEnd,name));
            } else if (c == ')' || c == ']' || c == '}') {
                char expected = c == ')' ? '(' : c == ']' ? '[' : '{';
                if (!stack.isEmpty() && stack.peek().delimiter == expected) stack.pop();
            } else if (c == ',' && !stack.isEmpty() && stack.peek().delimiter == '(') {
                stack.peek().commas++;
            }
        }
        if (lineComment || blockComment) return null;
        for (Frame f : stack) {
            if (f.delimiter == '(' && !f.name.isEmpty()) return new Call(f.name, f.nameEnd, f.offset, f.commas);
            // Don't leak the outer call into a lambda/anonymous class body.
            if (f.delimiter == '{') break;
        }
        return null;
    }

    // Recognize explicit generic type lists without treating ordinary comparisons as brackets.
    private static boolean looksLikeTypeArguments(CharSequence source, int opening) {
        int depth=1;
        for (int i=opening+1; i<source.length() && i-opening<1024; i++) {
            char c=source.charAt(i);
            if (c=='<') depth++;
            else if (c=='>' && --depth==0) {
                int next=i+1;
                while (next<source.length() && Character.isWhitespace(source.charAt(next))) next++;
                if (next==source.length()) return false;
                char following=source.charAt(next);
                return following=='(' || following=='.' || following=='[' || following==':'
                        || (opening>0 && source.charAt(opening-1)=='.' && Character.isJavaIdentifierStart(following));
            } else if (c!='>' && !Character.isJavaIdentifierPart(c) && !Character.isWhitespace(c)
                    && c!=',' && c!='.' && c!='?' && c!='[' && c!=']' && c!='&') return false;
        }
        return false;
    }

    public static final class Signature {
        public final String methodLabel, returnType;
        public final List<String> parameters;
        public Signature(String label, String returnType, List<String> parameters) {
            this.methodLabel = label; this.returnType = returnType;
            this.parameters = Collections.unmodifiableList(new ArrayList<>(parameters));
        }
        public int highlightedParameter(int active) {
            if (active < parameters.size()) return active;
            if (!parameters.isEmpty() && parameters.get(parameters.size()-1).contains("...")) return parameters.size()-1;
            return -1;
        }
    }

    public static final class Help {
        public final Call call;
        public final List<Signature> signatures;
        public final int preferredIndex;
        Help(Call call, List<Signature> signatures, int preferredIndex) {
            this.call = call; this.signatures = Collections.unmodifiableList(new ArrayList<>(signatures));
            this.preferredIndex = preferredIndex;
        }
    }

    public static Help fromLanguageServer(String source, int cursor, List<Signature> signatures,
            int preferred, int activeParameter) {
        if (signatures.isEmpty()) return null;
        int index = Math.max(0, Math.min(preferred, signatures.size() - 1));
        Call parsed = new JavaSignatureHelpEngine().findCall(source, cursor);
        Call call = parsed == null
                ? new Call(signatures.get(index).methodLabel, cursor, cursor, Math.max(0, activeParameter))
                : new Call(parsed.name, parsed.nameEnd, parsed.openOffset, Math.max(0, activeParameter));
        return new Help(call, signatures, index);
    }

    /** Parses existing symbol signatures without guessing missing parameter names. */
    public Help fromCandidates(Call call, List<CompletionCandidate> candidates) {
        if (call == null) return null;
        Map<String,Signature> unique = new LinkedHashMap<>();
        for (CompletionCandidate candidate : candidates) {
            if (candidate.getKind() != SuggestionKind.METHOD || !call.name.equals(candidate.getLabel())) continue;
            String detail = candidate.getDetailSignature();
            int open = detail.indexOf('('), close = detail.lastIndexOf(')');
            if (open < 0 || close < open) continue;
            List<String> params = splitParameters(detail.substring(open+1,close));
            String label = detail.substring(0,open).trim();
            StringBuilder key = new StringBuilder(call.name);
            for (String param : params) key.append('|').append(parameterType(param));
            Signature sig = new Signature(label,candidate.getTypeBadge(),params);
            Signature previous = unique.get(key.toString());
            if (previous == null || namedCount(sig) > namedCount(previous)) unique.put(key.toString(),sig);
        }
        List<Signature> signatures = new ArrayList<>(unique.values());
        if (signatures.isEmpty()) return null;
        int preferred = 0;
        for (int i=0; i<signatures.size(); i++) {
            if (signatures.get(i).highlightedParameter(call.activeParameter) >= 0) { preferred = i; break; }
        }
        return new Help(call,signatures,preferred);
    }

    private static int namedCount(Signature sig) {
        int count=0;
        for (String p : sig.parameters) if (!parameterType(p).equals(p.trim())) count++;
        return count;
    }

    private static String parameterType(String param) {
        return param.trim().replaceFirst("^final\\s+","").replaceFirst("\\s+[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*$","");
    }

    static List<String> splitParameters(String text) {
        List<String> result = new ArrayList<>();
        int angle=0, paren=0, bracket=0, brace=0, start=0;
        char quote=0;
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if (quote != 0) { if (c=='\\') i++; else if (c==quote) quote=0; continue; }
            if (c=='"' || c=='\'') { quote=c; continue; }
            if (c=='<') angle++;
            else if (c=='>') angle=Math.max(0,angle-1);
            else if (c=='(') paren++;
            else if (c==')') paren--;
            else if (c=='[') bracket++;
            else if (c==']') bracket--;
            else if (c=='{') brace++;
            else if (c=='}') brace--;
            else if (c==',' && angle==0 && paren==0 && bracket==0 && brace==0) {
                result.add(text.substring(start,i).trim()); start=i+1;
            }
        }
        String tail=text.substring(start).trim();
        if (!tail.isEmpty()) result.add(tail);
        return result;
    }
}
