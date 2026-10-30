package com.example.core.formatter;

/**
 * Immutable configuration parameters for source code formatting and auto-indentation.
 * Responsibility: Hold formatting preferences and detect indentation patterns from existing files
 * in O(1) bounded time with zero full-file string copies or regex splits.
 */
public final class FormatConfig {
    private static final int MAX_SAMPLE_CHARS = 8192;
    private static final int MAX_SAMPLE_NON_EMPTY_LINES = 80;

    private final int indentSize;
    private final boolean useTabs;
    private final boolean trimTrailingSpaces;
    private final int maxConsecutiveBlankLines;

    public FormatConfig(int indentSize, boolean trimTrailingSpaces, int maxConsecutiveBlankLines) {
        this(indentSize, false, trimTrailingSpaces, maxConsecutiveBlankLines);
    }

    public FormatConfig(
            int indentSize,
            boolean useTabs,
            boolean trimTrailingSpaces,
            int maxConsecutiveBlankLines
    ) {
        this.indentSize = Math.max(1, indentSize);
        this.useTabs = useTabs;
        this.trimTrailingSpaces = trimTrailingSpaces;
        this.maxConsecutiveBlankLines = Math.max(1, maxConsecutiveBlankLines);
    }

    public static FormatConfig standardJava() {
        return new FormatConfig(4, false, true, 1);
    }

    /**
     * Detects the indentation pattern (tab vs spaces, 2-space vs 4-space) from existing file content.
     */
    public static FormatConfig detectFromSource(String rawSource) {
        return detectFromSource(rawSource, "");
    }

    /**
     * Detects the indentation pattern from existing file content and optional file name / extension.
     * Scans a bounded prefix of the file directly without allocating full-file line arrays.
     */
    public static FormatConfig detectFromSource(String rawSource, String fileNameOrExt) {
        boolean defaultTwoSpaces = isTwoSpaceDefaultExtension(fileNameOrExt);
        if (rawSource == null || rawSource.isEmpty()) {
            return new FormatConfig(defaultTwoSpaces ? 2 : 4, false, true, 1);
        }

        final int limit = Math.min(rawSource.length(), MAX_SAMPLE_CHARS);
        int tabIndentedLines = 0;
        int spaceIndentedLines = 0;
        int twoSpaceSteps = 0;
        int fourSpaceSteps = 0;
        int twoSpaceOddMultiples = 0;
        int fourSpaceMultiples = 0;
        int prevSpaces = 0;
        int sampledLines = 0;

        int lineStart = 0;
        while (lineStart < limit && sampledLines < MAX_SAMPLE_NON_EMPTY_LINES) {
            int lineEnd = lineStart;
            while (lineEnd < limit) {
                char ch = rawSource.charAt(lineEnd);
                if (ch == '\n' || ch == '\r') {
                    break;
                }
                lineEnd++;
            }

            int nextStart = lineEnd + 1;
            if (lineEnd < limit && rawSource.charAt(lineEnd) == '\r'
                    && nextStart < limit && rawSource.charAt(nextStart) == '\n') {
                nextStart++;
            }

            if (lineEnd > lineStart) {
                char firstChar = rawSource.charAt(lineStart);
                if (firstChar == '\t') {
                    // Check that the line has non-whitespace content and isn't a block comment '*' line
                    int nonWs = lineStart;
                    while (nonWs < lineEnd && (rawSource.charAt(nonWs) == '\t' || rawSource.charAt(nonWs) == ' ')) {
                        nonWs++;
                    }
                    if (nonWs < lineEnd && rawSource.charAt(nonWs) != '*') {
                        tabIndentedLines++;
                        sampledLines++;
                    }
                } else {
                    int spaces = 0;
                    int pos = lineStart;
                    while (pos < lineEnd && rawSource.charAt(pos) == ' ') {
                        spaces++;
                        pos++;
                    }
                    // Skip blank lines and Javadoc '*' continuation lines
                    if (pos < lineEnd && rawSource.charAt(pos) != '*' && rawSource.charAt(pos) != '\t') {
                        sampledLines++;
                        if (spaces > 0) {
                            spaceIndentedLines++;
                            if (spaces % 4 == 0) {
                                fourSpaceMultiples++;
                            } else if (spaces % 2 == 0) {
                                twoSpaceOddMultiples++;
                            }

                            int delta = Math.abs(spaces - prevSpaces);
                            if (delta == 2) {
                                twoSpaceSteps++;
                            } else if (delta == 4) {
                                fourSpaceSteps++;
                            }
                        }
                        prevSpaces = spaces;
                    }
                }
            }

            lineStart = nextStart;
        }

        if (tabIndentedLines > spaceIndentedLines && tabIndentedLines > 0) {
            return new FormatConfig(4, true, true, 1);
        }

        if (spaceIndentedLines == 0) {
            return new FormatConfig(defaultTwoSpaces ? 2 : 4, false, true, 1);
        }

        boolean prefersTwoSpaces = (twoSpaceSteps > fourSpaceSteps && twoSpaceOddMultiples > 0)
                || (twoSpaceOddMultiples > fourSpaceMultiples);
        return new FormatConfig(prefersTwoSpaces ? 2 : 4, false, true, 1);
    }

    private static boolean isTwoSpaceDefaultExtension(String fileNameOrExt) {
        if (fileNameOrExt == null || fileNameOrExt.isEmpty()) {
            return false;
        }
        String lower = fileNameOrExt.toLowerCase();
        return lower.endsWith(".xml")
                || lower.equals("xml")
                || lower.endsWith(".json")
                || lower.equals("json")
                || lower.endsWith(".yml")
                || lower.endsWith(".yaml");
    }

    public int getIndentSize() {
        return indentSize;
    }

    public boolean isUseTabs() {
        return useTabs;
    }

    public boolean isTrimTrailingSpaces() {
        return trimTrailingSpaces;
    }

    public int getMaxConsecutiveBlankLines() {
        return maxConsecutiveBlankLines;
    }

    public String getIndentUnit() {
        if (useTabs) {
            return "\t";
        }
        if (indentSize == 4) {
            return "    ";
        }
        if (indentSize == 2) {
            return "  ";
        }
        StringBuilder sb = new StringBuilder(indentSize);
        for (int i = 0; i < indentSize; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }

    public String repeatIndent(int levels) {
        int safeLevels = Math.max(0, levels);
        if (safeLevels == 0) {
            return "";
        }
        String unit = getIndentUnit();
        StringBuilder sb = new StringBuilder(unit.length() * safeLevels);
        for (int i = 0; i < safeLevels; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }
}
