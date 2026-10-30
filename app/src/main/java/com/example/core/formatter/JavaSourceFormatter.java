package com.example.core.formatter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Pure deterministic source code formatter and smart live auto-indenter.
 * Responsibility:
 * 1. Normalize indentation, K&R brace alignment, switch/case blocks, continuation lines,
 *    inline operator/keyword spacing, and XML tag hierarchy.
 * 2. Provide real-time Enter (newline) auto-indentation and closing-brace auto-dedent
 *    adapted to the active file's indentation pattern.
 * Zero knowledge of Android UI widgets or file storage.
 */
public final class JavaSourceFormatter {

    public static final class FormatResult {
        public final String formattedText;
        public final int updatedCursorIndex;

        public FormatResult(String formattedText, int updatedCursorIndex) {
            this.formattedText = formattedText;
            this.updatedCursorIndex = updatedCursorIndex;
        }
    }

    public static final class EditTransformResult {
        public final String text;
        public final int cursorIndex;
        public final boolean transformed;

        public EditTransformResult(String text, int cursorIndex, boolean transformed) {
            this.text = text;
            this.cursorIndex = cursorIndex;
            this.transformed = transformed;
        }
    }

    public String format(String rawSource, FormatConfig config) {
        return format(rawSource, "", config);
    }

    public String format(String rawSource, String fileNameOrExt, FormatConfig config) {
        if (rawSource == null || rawSource.isEmpty()) {
            return "";
        }
        FormatConfig activeConfig = config != null
                ? config
                : FormatConfig.detectFromSource(rawSource, fileNameOrExt);

        if (isXmlSource(rawSource, fileNameOrExt)) {
            return formatXml(rawSource, activeConfig);
        }

        String normalized = rawSource.replace("\r\n", "\n").replace('\r', '\n');
        List<String> rawLines = splitNormalizedLines(normalized);
        List<String> expandedLines = expandAndNormalizeStructuralLines(rawLines);

        StringBuilder out = new StringBuilder(normalized.length() + 128);
        String indentUnit = activeConfig.getIndentUnit();

        int braceIndentLevel = 0;
        int parenDepth = 0;
        int consecutiveBlankLines = 0;
        boolean inBlockComment = false;
        boolean prevEndedWithContinuation = false;
        boolean prevWasBracelessControl = false;

        Deque<Integer> switchBraceLevels = new ArrayDeque<>();
        Deque<Boolean> switchInCaseBody = new ArrayDeque<>();

        for (int idx = 0; idx < expandedLines.size(); idx++) {
            String trimmed = expandedLines.get(idx).trim();

            if (trimmed.isEmpty()) {
                consecutiveBlankLines++;
                if (consecutiveBlankLines <= activeConfig.getMaxConsecutiveBlankLines()
                        && idx < expandedLines.size() - 1
                        && out.length() > 0) {
                    out.append('\n');
                }
                prevEndedWithContinuation = false;
                prevWasBracelessControl = false;
                continue;
            }
            consecutiveBlankLines = 0;

            boolean startingInBlockComment = inBlockComment;
            int leadingCloseBraces = startingInBlockComment ? 0 : countLeadingCloseBraces(trimmed);
            int leadingCloseParens = startingInBlockComment ? 0 : countLeadingCloseParens(trimmed);

            // Check if closing brace exits an active switch block
            int tempBraceLevel = braceIndentLevel;
            for (int c = 0; c < leadingCloseBraces; c++) {
                tempBraceLevel = Math.max(0, tempBraceLevel - 1);
                if (!switchBraceLevels.isEmpty() && tempBraceLevel < switchBraceLevels.peek()) {
                    switchBraceLevels.pop();
                    switchInCaseBody.pop();
                }
            }

            boolean isCaseOrDefault = !startingInBlockComment && isSwitchLabelLine(trimmed);
            if (isCaseOrDefault && !switchInCaseBody.isEmpty()) {
                switchInCaseBody.pop();
                switchInCaseBody.push(false);
            }

            int caseBodyExtraIndent = (!switchInCaseBody.isEmpty() && switchInCaseBody.peek() && !isCaseOrDefault)
                    ? 1
                    : 0;

            int effectiveBraceIndent = Math.max(0, braceIndentLevel - leadingCloseBraces);
            int effectiveParenExtra = Math.max(0, parenDepth - leadingCloseParens) > 0 ? 1 : 0;

            boolean startsWithChainDot = !startingInBlockComment
                    && (trimmed.startsWith(".") || (trimmed.startsWith("?") || (trimmed.startsWith(":") && !isCaseOrDefault)));
            int continuationExtra = (!startingInBlockComment
                    && leadingCloseBraces == 0
                    && (startsWithChainDot || prevEndedWithContinuation)) ? 1 : 0;

            int singleStmtControlExtra = (!startingInBlockComment
                    && leadingCloseBraces == 0
                    && !trimmed.startsWith("{")
                    && prevWasBracelessControl) ? 1 : 0;

            int totalIndentLevels = effectiveBraceIndent
                    + caseBodyExtraIndent
                    + Math.max(effectiveParenExtra, Math.max(continuationExtra, singleStmtControlExtra));

            appendIndent(out, indentUnit, totalIndentLevels);
            if (startingInBlockComment && (trimmed.startsWith("*") || trimmed.startsWith("*/"))) {
                out.append(' ');
            }

            String cleanedLine = normalizeInlineSpacing(trimmed, startingInBlockComment);
            out.append(cleanedLine);
            if (idx < expandedLines.size() - 1) {
                out.append('\n');
            }

            LineScanMetrics metrics = scanLineMetrics(cleanedLine, startingInBlockComment);
            inBlockComment = metrics.inBlockCommentAfter;

            int nextBraceLevel = Math.max(0, braceIndentLevel + metrics.netBraceDelta);
            while (!switchBraceLevels.isEmpty() && nextBraceLevel < switchBraceLevels.peek()) {
                switchBraceLevels.pop();
                switchInCaseBody.pop();
            }

            if (!startingInBlockComment && isSwitchHeaderWithOpenBrace(cleanedLine, metrics.netBraceDelta)) {
                switchBraceLevels.push(nextBraceLevel);
                switchInCaseBody.push(false);
            } else if (isCaseOrDefault && !switchInCaseBody.isEmpty()) {
                switchInCaseBody.pop();
                switchInCaseBody.push(!cleanedLine.contains("break;") && !cleanedLine.endsWith("}"));
            }

            braceIndentLevel = nextBraceLevel;
            parenDepth = Math.max(0, parenDepth + metrics.netParenDelta);

            if (!inBlockComment) {
                String codeWithoutComment = stripTrailingLineComment(cleanedLine).trim();
                prevWasBracelessControl = isBracelessControlHeader(codeWithoutComment);
                prevEndedWithContinuation = !prevWasBracelessControl
                        && !isCaseOrDefault
                        && endsWithContinuationOperator(codeWithoutComment);
            } else {
                prevWasBracelessControl = false;
                prevEndedWithContinuation = false;
            }
        }

        trimTrailingWhitespaceAndNewlines(out);
        return out.toString();
    }

    /**
     * Formats source code and computes the corresponding cursor index in the formatted output
     * by preserving the logical line and non-whitespace character offset.
     */
    public FormatResult formatWithCursor(
            String rawSource,
            int cursorIndex,
            String fileNameOrExt,
            FormatConfig config
    ) {
        if (rawSource == null || rawSource.isEmpty()) {
            return new FormatResult("", 0);
        }
        int safeCursor = Math.max(0, Math.min(cursorIndex, rawSource.length()));

        // Count non-whitespace characters before the cursor in rawSource
        int nonWsBeforeCursor = 0;
        for (int i = 0; i < safeCursor; i++) {
            if (!Character.isWhitespace(rawSource.charAt(i))) {
                nonWsBeforeCursor++;
            }
        }

        String formatted = format(rawSource, fileNameOrExt, config);
        if (nonWsBeforeCursor == 0) {
            return new FormatResult(formatted, 0);
        }

        int seenNonWs = 0;
        int mappedCursor = formatted.length();
        for (int i = 0; i < formatted.length(); i++) {
            if (!Character.isWhitespace(formatted.charAt(i))) {
                seenNonWs++;
                if (seenNonWs == nonWsBeforeCursor) {
                    mappedCursor = i + 1;
                    break;
                }
            }
        }
        return new FormatResult(formatted, Math.max(0, Math.min(mappedCursor, formatted.length())));
    }

    /**
     * Handles smart auto-indentation when the user presses Enter ('\n') and automatic
     * dedent when the user types '}' on a whitespace-only line, respecting the file's
     * detected indentation pattern (4 spaces, 2 spaces, or tabs).
     */
    public EditTransformResult applySmartTypingAdjustments(
            String oldText,
            int oldSelectionStart,
            int oldSelectionEnd,
            String newText,
            int newCursorIndex,
            String fileNameOrExt
    ) {
        if (oldText == null || newText == null) {
            return new EditTransformResult(newText != null ? newText : "", newCursorIndex, false);
        }

        int selMin = Math.max(0, Math.min(oldSelectionStart, oldSelectionEnd));
        int selMax = Math.max(0, Math.max(oldSelectionStart, oldSelectionEnd));
        int replacedLen = selMax - selMin;
        int netInserted = newText.length() - (oldText.length() - replacedLen);

        if (netInserted == 1 && newCursorIndex > 0 && newCursorIndex <= newText.length()) {
            char typedChar = newText.charAt(newCursorIndex - 1);
            if (typedChar == '\n') {
                return handleEnterNewline(oldText, newText, newCursorIndex - 1, fileNameOrExt);
            }
            if (typedChar == '}') {
                return handleClosingBraceTyped(oldText, newText, newCursorIndex - 1, fileNameOrExt);
            }
        }

        return new EditTransformResult(newText, newCursorIndex, false);
    }

    private EditTransformResult handleEnterNewline(
            String oldText,
            String newText,
            int newlineIndex,
            String fileNameOrExt
    ) {
        FormatConfig detectedConfig = FormatConfig.detectFromSource(oldText, fileNameOrExt);
        String indentUnit = detectedConfig.getIndentUnit();

        int prevLineStart = newlineIndex > 0 ? newText.lastIndexOf('\n', newlineIndex - 1) + 1 : 0;
        String lineBeforeEnter = newText.substring(prevLineStart, newlineIndex);

        int nextLineEnd = newText.indexOf('\n', newlineIndex + 1);
        if (nextLineEnd == -1) {
            nextLineEnd = newText.length();
        }
        String remainderOnLine = newText.substring(newlineIndex + 1, nextLineEnd);

        // Determine base indentation from the current line or file structure
        String baseIndent;
        String trimmedBefore = stripTrailingLineComment(lineBeforeEnter).trim();
        boolean prevLineWasWhitespaceOnly = lineBeforeEnter.trim().isEmpty();

        if (!prevLineWasWhitespaceOnly) {
            baseIndent = extractLeadingWhitespace(lineBeforeEnter);
        } else if (!lineBeforeEnter.isEmpty()) {
            baseIndent = lineBeforeEnter;
        } else {
            baseIndent = computeStructuralIndentAtOffset(newText, prevLineStart, indentUnit);
        }

        String trimmedRemainder = remainderOnLine.trim();
        int leadingWsInRemainder = countLeadingHorizontalWhitespace(remainderOnLine);

        // 1. Check if Enter was pressed directly between an opening and closing pair: {|}, (|), [|], or <tag>|</tag>
        boolean betweenBraces = trimmedBefore.endsWith("{") && trimmedRemainder.startsWith("}");
        boolean betweenParens = trimmedBefore.endsWith("(") && trimmedRemainder.startsWith(")");
        boolean betweenBrackets = trimmedBefore.endsWith("[") && trimmedRemainder.startsWith("]");
        boolean betweenXmlTags = isUnclosedXmlOpeningTag(trimmedBefore) && trimmedRemainder.startsWith("</");

        if (betweenBraces || betweenParens || betweenBrackets || betweenXmlTags) {
            String innerIndent = baseIndent + indentUnit;
            StringBuilder sb = new StringBuilder(newText.length() + innerIndent.length() + baseIndent.length() + 4);
            if (prevLineWasWhitespaceOnly && !lineBeforeEnter.isEmpty()) {
                // Strip trailing whitespace from the blank line above
                sb.append(newText, 0, prevLineStart);
            } else {
                sb.append(newText, 0, newlineIndex);
            }
            sb.append('\n');
            sb.append(innerIndent);
            int targetCursor = sb.length();
            sb.append('\n');
            sb.append(baseIndent);
            sb.append(newText, newlineIndex + 1 + leadingWsInRemainder, newText.length());
            return new EditTransformResult(sb.toString(), targetCursor, true);
        }

        // 2. Check Javadoc / Block comment continuation: /** or /* or *
        if (trimmedBefore.startsWith("/**") && !trimmedBefore.contains("*/")) {
            boolean hasClosingCommentLater = hasClosingBlockCommentAhead(newText, newlineIndex + 1);
            StringBuilder sb = new StringBuilder(newText.length() + baseIndent.length() * 2 + 12);
            sb.append(newText, 0, newlineIndex + 1);
            sb.append(baseIndent).append(" * ");
            int targetCursor = sb.length();
            if (!hasClosingCommentLater) {
                sb.append('\n').append(baseIndent).append(" */");
            }
            sb.append(newText, newlineIndex + 1 + leadingWsInRemainder, newText.length());
            return new EditTransformResult(sb.toString(), targetCursor, true);
        }

        if (trimmedBefore.startsWith("/*") && !trimmedBefore.contains("*/")) {
            String nextIndent = baseIndent + " * ";
            return insertIndentationAtNewline(
                    newText,
                    prevLineStart,
                    newlineIndex,
                    leadingWsInRemainder,
                    prevLineWasWhitespaceOnly,
                    nextIndent
            );
        }

        if (trimmedBefore.startsWith("*") && !trimmedBefore.startsWith("*/")) {
            String nextIndent = baseIndent + "* ";
            return insertIndentationAtNewline(
                    newText,
                    prevLineStart,
                    newlineIndex,
                    leadingWsInRemainder,
                    prevLineWasWhitespaceOnly,
                    nextIndent
            );
        }

        // 3. Determine whether the new line should step in (+1 indentUnit) or step back (-1 indentUnit)
        boolean shouldStepIn = trimmedBefore.endsWith("{")
                || trimmedBefore.endsWith("(")
                || trimmedBefore.endsWith("[")
                || isSwitchLabelLine(trimmedBefore)
                || isBracelessControlHeader(trimmedBefore)
                || isUnclosedXmlOpeningTag(trimmedBefore);

        String targetIndent;
        if (shouldStepIn) {
            targetIndent = baseIndent + indentUnit;
        } else if (trimmedRemainder.startsWith("}") || trimmedRemainder.startsWith(")") || trimmedRemainder.startsWith("]")) {
            targetIndent = removeOneIndentUnit(baseIndent, indentUnit, detectedConfig.getIndentSize());
        } else if (!prevLineWasWhitespaceOnly && wasSingleStatementUnderBracelessControl(newText, prevLineStart, trimmedBefore)) {
            targetIndent = removeOneIndentUnit(baseIndent, indentUnit, detectedConfig.getIndentSize());
        } else {
            targetIndent = baseIndent;
        }

        return insertIndentationAtNewline(
                newText,
                prevLineStart,
                newlineIndex,
                leadingWsInRemainder,
                prevLineWasWhitespaceOnly,
                targetIndent
        );
    }

    private EditTransformResult insertIndentationAtNewline(
            String newText,
            int prevLineStart,
            int newlineIndex,
            int leadingWsInRemainder,
            boolean prevLineWasWhitespaceOnly,
            String targetIndent
    ) {
        StringBuilder sb = new StringBuilder(newText.length() + targetIndent.length() + 2);
        if (prevLineWasWhitespaceOnly && newlineIndex > prevLineStart) {
            // Clean trailing spaces on the blank line above
            sb.append(newText, 0, prevLineStart);
        } else {
            sb.append(newText, 0, newlineIndex);
        }
        sb.append('\n');
        sb.append(targetIndent);
        int targetCursor = sb.length();
        sb.append(newText, newlineIndex + 1 + leadingWsInRemainder, newText.length());
        return new EditTransformResult(sb.toString(), targetCursor, true);
    }

    private EditTransformResult handleClosingBraceTyped(
            String oldText,
            String newText,
            int braceIndex,
            String fileNameOrExt
    ) {
        int lineStart = braceIndex > 0 ? newText.lastIndexOf('\n', braceIndex - 1) + 1 : 0;
        String beforeBraceOnLine = newText.substring(lineStart, braceIndex);

        // Only auto-dedent if '}' is the first non-whitespace character on this line
        if (!beforeBraceOnLine.trim().isEmpty() || beforeBraceOnLine.isEmpty()) {
            return new EditTransformResult(newText, braceIndex + 1, false);
        }

        FormatConfig detectedConfig = FormatConfig.detectFromSource(oldText, fileNameOrExt);
        String indentUnit = detectedConfig.getIndentUnit();

        // Compute the structural open-brace depth before this line, and subtract 1 for this '}'
        int openBracesBeforeLine = computeOpenBraceDepthBefore(newText, lineStart);
        int expectedLevel = Math.max(0, openBracesBeforeLine - 1);
        String expectedIndent = detectedConfig.repeatIndent(expectedLevel);

        if (beforeBraceOnLine.equals(expectedIndent)) {
            return new EditTransformResult(newText, braceIndex + 1, false);
        }

        // Only dedent (never push '}' further right than the user already had it)
        int currentVisualWidth = visualWidth(beforeBraceOnLine, detectedConfig.getIndentSize());
        int expectedVisualWidth = visualWidth(expectedIndent, detectedConfig.getIndentSize());
        String replacementIndent = currentVisualWidth > expectedVisualWidth
                ? expectedIndent
                : removeOneIndentUnit(beforeBraceOnLine, indentUnit, detectedConfig.getIndentSize());

        if (replacementIndent.equals(beforeBraceOnLine)) {
            return new EditTransformResult(newText, braceIndex + 1, false);
        }

        StringBuilder sb = new StringBuilder(newText.length());
        sb.append(newText, 0, lineStart);
        sb.append(replacementIndent);
        sb.append('}');
        int newCursor = sb.length();
        sb.append(newText, braceIndex + 1, newText.length());
        return new EditTransformResult(sb.toString(), newCursor, true);
    }

    private static String computeStructuralIndentAtOffset(String text, int offset, String indentUnit) {
        int safeOffset = Math.max(0, Math.min(offset, text.length()));
        // Look upward for the nearest non-blank line first
        int searchPos = safeOffset - 1;
        while (searchPos >= 0) {
            int lineStart = searchPos > 0 ? text.lastIndexOf('\n', searchPos - 1) + 1 : 0;
            String line = text.substring(lineStart, searchPos + 1);
            String trimmed = stripTrailingLineComment(line).trim();
            if (!trimmed.isEmpty()) {
                String lead = extractLeadingWhitespace(line);
                if (trimmed.endsWith("{")
                        || trimmed.endsWith("(")
                        || trimmed.endsWith("[")
                        || isSwitchLabelLine(trimmed)
                        || isBracelessControlHeader(trimmed)
                        || isUnclosedXmlOpeningTag(trimmed)) {
                    return lead + indentUnit;
                }
                return lead;
            }
            searchPos = lineStart - 2;
        }

        int depth = computeOpenBraceDepthBefore(text, safeOffset);
        StringBuilder sb = new StringBuilder(depth * indentUnit.length());
        for (int i = 0; i < depth; i++) {
            sb.append(indentUnit);
        }
        return sb.toString();
    }

    private static int computeOpenBraceDepthBefore(String text, int limitOffset) {
        int safeLimit = Math.max(0, Math.min(limitOffset, text.length()));
        int depth = 0;
        boolean inString = false;
        boolean inChar = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < safeLimit; i++) {
            char c = text.charAt(i);
            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && i + 1 < safeLimit && text.charAt(i + 1) == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            if (c == '\\' && (inString || inChar) && i + 1 < safeLimit) {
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
            if (c == '/' && i + 1 < safeLimit) {
                char next = text.charAt(i + 1);
                if (next == '/') {
                    inLineComment = true;
                    i++;
                    continue;
                } else if (next == '*') {
                    inBlockComment = true;
                    i++;
                    continue;
                }
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth = Math.max(0, depth - 1);
            }
        }
        return depth;
    }

    private static boolean wasSingleStatementUnderBracelessControl(
            String text,
            int currentLineStart,
            String trimmedCurrentLine
    ) {
        if (!trimmedCurrentLine.endsWith(";") || currentLineStart <= 0) {
            return false;
        }
        int prevLineEnd = currentLineStart - 1;
        int prevLineStart = prevLineEnd > 0 ? text.lastIndexOf('\n', prevLineEnd - 1) + 1 : 0;
        String prevLine = stripTrailingLineComment(text.substring(prevLineStart, prevLineEnd)).trim();
        return isBracelessControlHeader(prevLine);
    }

    private static boolean hasClosingBlockCommentAhead(String text, int startOffset) {
        for (int i = Math.max(0, startOffset); i + 1 < text.length(); i++) {
            char c = text.charAt(i);
            char next = text.charAt(i + 1);
            if (c == '/' && next == '*') {
                return false;
            }
            if (c == '*' && next == '/') {
                return true;
            }
        }
        return false;
    }

    private static boolean isUnclosedXmlOpeningTag(String trimmedLine) {
        if (!trimmedLine.startsWith("<")
                || trimmedLine.startsWith("</")
                || trimmedLine.startsWith("<?")
                || trimmedLine.startsWith("<!")
                || !trimmedLine.endsWith(">")
                || trimmedLine.endsWith("/>")) {
            return false;
        }
        return !trimmedLine.contains("</");
    }

    private static String extractLeadingWhitespace(String line) {
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
            } else {
                break;
            }
        }
        return line.substring(0, i);
    }

    private static int countLeadingHorizontalWhitespace(String s) {
        int i = 0;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private static int visualWidth(String ws, int tabSize) {
        int width = 0;
        for (int i = 0; i < ws.length(); i++) {
            width += (ws.charAt(i) == '\t') ? tabSize : 1;
        }
        return width;
    }

    private static String removeOneIndentUnit(String indent, String indentUnit, int indentSize) {
        if (indent.isEmpty()) {
            return "";
        }
        if (indent.endsWith(indentUnit)) {
            return indent.substring(0, indent.length() - indentUnit.length());
        }
        if (indent.endsWith("\t")) {
            return indent.substring(0, indent.length() - 1);
        }
        int removeCount = Math.min(indent.length(), indentSize);
        int cut = indent.length();
        while (cut > 0 && (indent.length() - cut) < removeCount && indent.charAt(cut - 1) == ' ') {
            cut--;
        }
        return indent.substring(0, cut);
    }

    private static List<String> splitNormalizedLines(String normalized) {
        String[] arr = normalized.split("\n", -1);
        List<String> list = new ArrayList<>(arr.length);
        for (String s : arr) {
            list.add(s);
        }
        return list;
    }

    /**
     * Expands cramped single-line method/control blocks (e.g. {@code public void run(){System.out.println("Hi");}})
     * into multi-line K&R blocks while preserving array initializers, annotations, lambdas, strings, and comments.
     * Also joins standalone Allman '{' and standalone 'else'/'catch'/'finally' onto their K&R lines.
     */
    private static List<String> expandAndNormalizeStructuralLines(List<String> rawLines) {
        List<String> splitPass = new ArrayList<>(rawLines.size() + 16);
        boolean inBlockComment = false;

        for (String rawLine : rawLines) {
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty() || inBlockComment || trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
                splitPass.add(rawLine);
                LineScanMetrics m = scanLineMetrics(trimmed, inBlockComment);
                inBlockComment = m.inBlockCommentAfter;
                continue;
            }

            if (shouldExpandSingleLineBlock(trimmed)) {
                List<String> expanded = splitCrampedBlockLine(trimmed);
                splitPass.addAll(expanded);
            } else {
                splitPass.add(rawLine);
            }
            LineScanMetrics m = scanLineMetrics(trimmed, inBlockComment);
            inBlockComment = m.inBlockCommentAfter;
        }

        // Join standalone '{' onto previous header line and standalone 'else'/'catch'/'finally' onto previous '}'
        List<String> merged = new ArrayList<>(splitPass.size());
        for (int i = 0; i < splitPass.size(); i++) {
            String current = splitPass.get(i).trim();
            if (current.equals("{") && !merged.isEmpty()) {
                int lastIdx = merged.size() - 1;
                String prev = merged.get(lastIdx).trim();
                if (!prev.isEmpty()
                        && !prev.startsWith("//")
                        && !prev.endsWith("*/")
                        && !prev.endsWith("{")
                        && !prev.endsWith(";")) {
                    merged.set(lastIdx, prev + " {");
                    continue;
                }
            }
            if ((current.equals("else")
                    || current.startsWith("else ")
                    || current.startsWith("else{")
                    || current.startsWith("catch")
                    || current.startsWith("finally"))
                    && !merged.isEmpty()) {
                int lastIdx = merged.size() - 1;
                String prev = merged.get(lastIdx).trim();
                if (prev.equals("}")) {
                    merged.set(lastIdx, "} " + current);
                    continue;
                }
            }
            merged.add(splitPass.get(i));
        }

        return merged;
    }

    private static boolean shouldExpandSingleLineBlock(String trimmed) {
        if (!trimmed.contains("{") || !trimmed.contains("}") || trimmed.startsWith("@")) {
            return false;
        }
        // Do not expand array initializers like `int[] a = {1, 2};` or `new String[]{"a"}` or `return new int[]{1};`
        int firstBrace = findFirstTokenOutsideLiterals(trimmed, '{');
        if (firstBrace < 0) {
            return false;
        }
        String beforeBrace = trimmed.substring(0, firstBrace).trim();
        if (beforeBrace.endsWith("=")
                || beforeBrace.endsWith("[]")
                || beforeBrace.contains("->")
                || beforeBrace.isEmpty()) {
            return false;
        }
        // Only expand if there is at least one statement with ';' inside `{ ... }`
        int lastBrace = trimmed.lastIndexOf('}');
        if (lastBrace <= firstBrace + 1) {
            return false;
        }
        String inside = trimmed.substring(firstBrace + 1, lastBrace).trim();
        return !inside.isEmpty() && inside.contains(";");
    }

    private static List<String> splitCrampedBlockLine(String trimmed) {
        List<String> result = new ArrayList<>(4);
        StringBuilder current = new StringBuilder();
        boolean inString = false;
        boolean inChar = false;
        int parenDepth = 0;

        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == '\\' && (inString || inChar) && i + 1 < trimmed.length()) {
                current.append(c).append(trimmed.charAt(i + 1));
                i++;
                continue;
            }
            if (!inChar && c == '"') {
                inString = !inString;
                current.append(c);
                continue;
            }
            if (!inString && c == '\'') {
                inChar = !inChar;
                current.append(c);
                continue;
            }
            if (inString || inChar) {
                current.append(c);
                continue;
            }
            if (c == '/' && i + 1 < trimmed.length() && trimmed.charAt(i + 1) == '/') {
                current.append(trimmed.substring(i));
                break;
            }
            if (c == '(') {
                parenDepth++;
                current.append(c);
                continue;
            }
            if (c == ')') {
                parenDepth = Math.max(0, parenDepth - 1);
                current.append(c);
                continue;
            }
            if (parenDepth == 0 && c == '{') {
                current.append('{');
                result.add(current.toString().trim());
                current.setLength(0);
                continue;
            }
            if (parenDepth == 0 && c == ';') {
                current.append(';');
                result.add(current.toString().trim());
                current.setLength(0);
                continue;
            }
            if (parenDepth == 0 && c == '}') {
                String pending = current.toString().trim();
                if (!pending.isEmpty()) {
                    result.add(pending);
                    current.setLength(0);
                }
                // Check if followed by `else`, `catch`, `finally`
                int restStart = i + 1;
                while (restStart < trimmed.length() && Character.isWhitespace(trimmed.charAt(restStart))) {
                    restStart++;
                }
                String rest = trimmed.substring(restStart);
                if (rest.startsWith("else") || rest.startsWith("catch") || rest.startsWith("finally")) {
                    current.append("} ");
                    i = restStart - 1;
                } else {
                    result.add("}");
                }
                continue;
            }
            current.append(c);
        }

        String tail = current.toString().trim();
        if (!tail.isEmpty()) {
            result.add(tail);
        }
        return result;
    }

    private static int findFirstTokenOutsideLiterals(String line, char target) {
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && (inString || inChar) && i + 1 < line.length()) {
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
            if (!inString && !inChar && c == target) {
                return i;
            }
        }
        return -1;
    }

    private static int countLeadingCloseBraces(String trimmed) {
        int count = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == '}') {
                count++;
            } else if (c != ' ' && c != '\t') {
                break;
            }
        }
        return count;
    }

    private static int countLeadingCloseParens(String trimmed) {
        int count = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == ')' || c == ']') {
                count++;
            } else if (c != ' ' && c != '\t') {
                break;
            }
        }
        return count;
    }

    private static boolean isSwitchLabelLine(String trimmed) {
        if (trimmed.startsWith("case ") || trimmed.startsWith("case\t") || trimmed.startsWith("case(")) {
            return trimmed.contains(":");
        }
        return trimmed.startsWith("default:") || trimmed.startsWith("default :");
    }

    private static boolean isSwitchHeaderWithOpenBrace(String cleanedLine, int netBraceDelta) {
        if (netBraceDelta <= 0) {
            return false;
        }
        return cleanedLine.startsWith("switch ") || cleanedLine.startsWith("switch(");
    }

    private static boolean isBracelessControlHeader(String codeWithoutComment) {
        if (codeWithoutComment.isEmpty()
                || codeWithoutComment.endsWith("{")
                || codeWithoutComment.endsWith(";")
                || codeWithoutComment.endsWith(",")) {
            return false;
        }
        if (codeWithoutComment.equals("else") || codeWithoutComment.equals("do")) {
            return true;
        }
        if (codeWithoutComment.startsWith("if ")
                || codeWithoutComment.startsWith("if(")
                || codeWithoutComment.startsWith("else if ")
                || codeWithoutComment.startsWith("else if(")
                || codeWithoutComment.startsWith("for ")
                || codeWithoutComment.startsWith("for(")
                || codeWithoutComment.startsWith("while ")
                || codeWithoutComment.startsWith("while(")) {
            return codeWithoutComment.endsWith(")") && hasBalancedParentheses(codeWithoutComment);
        }
        return false;
    }

    private static boolean hasBalancedParentheses(String s) {
        int depth = 0;
        boolean seenOpen = false;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && (inString || inChar) && i + 1 < s.length()) {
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
                seenOpen = true;
            } else if (c == ')') {
                depth--;
            }
        }
        return seenOpen && depth == 0;
    }

    private static boolean endsWithContinuationOperator(String code) {
        if (code.isEmpty()
                || code.endsWith("{")
                || code.endsWith("}")
                || code.endsWith(";")) {
            return false;
        }
        return code.endsWith("=")
                || code.endsWith("+")
                || code.endsWith("-")
                || code.endsWith("&&")
                || code.endsWith("||")
                || code.endsWith("->")
                || code.endsWith("?");
    }

    private static String stripTrailingLineComment(String line) {
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && (inString || inChar) && i + 1 < line.length()) {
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
            if (!inString && !inChar && c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    /**
     * Token-aware inline spacing normalization outside string/char literals and comments:
     * - Collapses multiple spaces/tabs into a single space
     * - Ensures space after control keywords: if (, for (, while (, switch (, catch (, try (, synchronized (
     * - Ensures space around braces and attached keywords: } else, } catch, } finally, else {, try {, finally {, do {
     * - Ensures space after ',' and ';' (in for-loops)
     * - Ensures space around binary '=', '==', '!=', '<=', '>=', '+=', '-=', '&&', '||', '->'
     */
    private static String normalizeInlineSpacing(String line, boolean startingInBlockComment) {
        if (startingInBlockComment || line.startsWith("//") || line.startsWith("/*") || line.startsWith("*")) {
            return line;
        }

        StringBuilder sb = new StringBuilder(line.length() + 16);
        boolean inString = false;
        boolean inChar = false;
        boolean inInlineBlockComment = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (inInlineBlockComment) {
                sb.append(c);
                if (c == '*' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                    sb.append('/');
                    i++;
                    inInlineBlockComment = false;
                }
                continue;
            }

            if (c == '\\' && (inString || inChar) && i + 1 < line.length()) {
                sb.append(c).append(line.charAt(i + 1));
                i++;
                continue;
            }
            if (c == '"' && !inChar) {
                inString = !inString;
                sb.append(c);
                continue;
            }
            if (c == '\'' && !inString) {
                inChar = !inChar;
                sb.append(c);
                continue;
            }
            if (inString || inChar) {
                sb.append(c);
                continue;
            }

            // Line or block comment start
            if (c == '/' && i + 1 < line.length()) {
                char next = line.charAt(i + 1);
                if (next == '/') {
                    if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') {
                        sb.append(' ');
                    }
                    sb.append(line.substring(i));
                    break;
                } else if (next == '*') {
                    inInlineBlockComment = true;
                    sb.append("/*");
                    i++;
                    continue;
                }
            }

            // Collapse horizontal whitespace outside literals
            if (c == ' ' || c == '\t') {
                if (sb.length() > 0) {
                    char prev = sb.charAt(sb.length() - 1);
                    if (prev != ' ' && prev != '(' && prev != '[') {
                        sb.append(' ');
                    }
                }
                continue;
            }

            // Remove trailing space before ')', ']', ';', ','
            if ((c == ')' || c == ']' || c == ';' || c == ',')
                    && sb.length() > 0
                    && sb.charAt(sb.length() - 1) == ' ') {
                sb.setLength(sb.length() - 1);
            }

            // Space before '(' if preceded by a control keyword (if, for, while, switch, catch, try, synchronized)
            if (c == '(' && endsWithControlKeyword(sb)) {
                sb.append(' ');
            }

            // Space before '{' when preceded by ')', ']', or identifier/keyword
            if (c == '{' && sb.length() > 0) {
                char prev = sb.charAt(sb.length() - 1);
                if (prev != ' ' && prev != '{' && prev != '(' && prev != '[') {
                    sb.append(' ');
                }
            }

            // Space after '}' when followed by identifier/keyword (e.g. `}else` -> `} else`)
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) == '}'
                    && (Character.isJavaIdentifierStart(c))) {
                sb.append(' ');
            }

            // Comma and semicolon spacing
            if (c == ',' || c == ';') {
                sb.append(c);
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next != ' ' && next != '\t' && next != ')' && next != '}' && next != '/') {
                        sb.append(' ');
                    }
                }
                continue;
            }

            // Multi-character operators: ->, ==, !=, <=, >=, +=, -=, *=, /=, &&, ||
            if (i + 1 < line.length()) {
                char next = line.charAt(i + 1);
                String twoChar = "" + c + next;
                if (twoChar.equals("->")
                        || twoChar.equals("==")
                        || twoChar.equals("!=")
                        || twoChar.equals("<=")
                        || twoChar.equals(">=")
                        || twoChar.equals("+=")
                        || twoChar.equals("-=")
                        || twoChar.equals("*=")
                        || twoChar.equals("/=")
                        || twoChar.equals("&&")
                        || twoChar.equals("||")) {
                    ensureTrailingSpace(sb);
                    sb.append(twoChar);
                    if (i + 2 < line.length() && line.charAt(i + 2) != ' ') {
                        sb.append(' ');
                    }
                    i++;
                    continue;
                }
            }

            // Simple assignment '=' (when not preceded by !, <, >, =, +, -, *, /, %, &, |, ^)
            if (c == '=') {
                char prevRaw = sb.length() > 0 ? sb.charAt(sb.length() - 1) : '\0';
                char nextRaw = (i + 1 < line.length()) ? line.charAt(i + 1) : '\0';
                if (nextRaw != '=' && prevRaw != '=' && prevRaw != '!' && prevRaw != '<' && prevRaw != '>'
                        && prevRaw != '+' && prevRaw != '-' && prevRaw != '*' && prevRaw != '/'
                        && prevRaw != '%' && prevRaw != '&' && prevRaw != '|' && prevRaw != '^') {
                    ensureTrailingSpace(sb);
                    sb.append('=');
                    if (nextRaw != '\0' && nextRaw != ' ') {
                        sb.append(' ');
                    }
                    continue;
                }
            }

            sb.append(c);
        }

        // Trim any trailing space on the line
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == ' ') {
            sb.setLength(sb.length() - 1);
        }
        return sb.toString();
    }

    private static void ensureTrailingSpace(StringBuilder sb) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ' && sb.charAt(sb.length() - 1) != '(') {
            sb.append(' ');
        }
    }

    private static boolean endsWithControlKeyword(StringBuilder sb) {
        String[] keywords = {"if", "for", "while", "switch", "catch", "try", "synchronized"};
        int len = sb.length();
        for (String kw : keywords) {
            int kwLen = kw.length();
            if (len >= kwLen && sb.subSequence(len - kwLen, len).toString().equals(kw)) {
                if (len == kwLen || !Character.isJavaIdentifierPart(sb.charAt(len - kwLen - 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static LineScanMetrics scanLineMetrics(String line, boolean inBlockComment) {
        int braceDelta = 0;
        int parenDelta = 0;
        boolean inString = false;
        boolean inChar = false;
        boolean blockComment = inBlockComment;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (blockComment) {
                if (c == '*' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                    blockComment = false;
                    i++;
                }
                continue;
            }
            if (c == '\\' && (inString || inChar) && i + 1 < line.length()) {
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
            if (c == '/' && i + 1 < line.length()) {
                char next = line.charAt(i + 1);
                if (next == '/') {
                    break;
                } else if (next == '*') {
                    blockComment = true;
                    i++;
                    continue;
                }
            }
            if (c == '{') {
                braceDelta++;
            } else if (c == '}') {
                braceDelta--;
            } else if (c == '(' || c == '[') {
                parenDelta++;
            } else if (c == ')' || c == ']') {
                parenDelta--;
            }
        }
        return new LineScanMetrics(braceDelta, parenDelta, blockComment);
    }

    private static boolean isXmlSource(String rawSource, String fileNameOrExt) {
        if (fileNameOrExt != null) {
            String lower = fileNameOrExt.toLowerCase();
            if (lower.endsWith(".xml") || lower.equals("xml")) {
                return true;
            }
        }
        String trimmed = rawSource.trim();
        return trimmed.startsWith("<?xml")
                || trimmed.startsWith("<manifest")
                || trimmed.startsWith("<resources")
                || trimmed.startsWith("<LinearLayout")
                || trimmed.startsWith("<vector")
                || trimmed.startsWith("<adaptive-icon");
    }

    private static String formatXml(String rawXml, FormatConfig config) {
        String normalized = rawXml.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        String indentUnit = config.getIndentUnit();
        StringBuilder out = new StringBuilder(normalized.length() + 64);

        int indentLevel = 0;
        int consecutiveBlankLines = 0;
        boolean inXmlComment = false;

        for (int idx = 0; idx < lines.length; idx++) {
            String trimmed = lines[idx].trim();
            if (trimmed.isEmpty()) {
                consecutiveBlankLines++;
                if (consecutiveBlankLines <= config.getMaxConsecutiveBlankLines()
                        && idx < lines.length - 1
                        && out.length() > 0) {
                    out.append('\n');
                }
                continue;
            }
            consecutiveBlankLines = 0;

            boolean startsWithCloseTag = !inXmlComment && trimmed.startsWith("</");
            int effectiveIndent = startsWithCloseTag ? Math.max(0, indentLevel - 1) : indentLevel;

            appendIndent(out, indentUnit, effectiveIndent);
            out.append(trimmed);
            if (idx < lines.length - 1) {
                out.append('\n');
            }

            if (trimmed.contains("<!--") && !trimmed.contains("-->")) {
                inXmlComment = true;
                continue;
            }
            if (inXmlComment) {
                if (trimmed.contains("-->")) {
                    inXmlComment = false;
                }
                continue;
            }

            if (startsWithCloseTag) {
                indentLevel = Math.max(0, indentLevel - 1);
            } else if (trimmed.startsWith("<")
                    && !trimmed.startsWith("<?")
                    && !trimmed.startsWith("<!")
                    && !trimmed.endsWith("/>")
                    && !trimmed.contains("</")) {
                indentLevel++;
            }
        }

        trimTrailingWhitespaceAndNewlines(out);
        return out.toString();
    }

    private static void appendIndent(StringBuilder sb, String indentUnit, int levels) {
        for (int i = 0; i < levels; i++) {
            sb.append(indentUnit);
        }
    }

    private static void trimTrailingWhitespaceAndNewlines(StringBuilder out) {
        int len = out.length();
        while (len > 0 && (out.charAt(len - 1) == '\n' || out.charAt(len - 1) == ' ' || out.charAt(len - 1) == '\t')) {
            len--;
        }
        out.setLength(len);
    }

    private static final class LineScanMetrics {
        final int netBraceDelta;
        final int netParenDelta;
        final boolean inBlockCommentAfter;

        LineScanMetrics(int netBraceDelta, int netParenDelta, boolean inBlockCommentAfter) {
            this.netBraceDelta = netBraceDelta;
            this.netParenDelta = netParenDelta;
            this.inBlockCommentAfter = inBlockCommentAfter;
        }
    }
}
