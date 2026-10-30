package com.example.core.formatter;

/**
 * Immutable configuration parameters for source code formatting and auto-indentation.
 * Responsibility: Hold formatting preferences and detect indentation patterns from existing files.
 */
public final class FormatConfig {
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
     */
    public static FormatConfig detectFromSource(String rawSource, String fileNameOrExt) {
        boolean defaultTwoSpaces = isTwoSpaceDefaultExtension(fileNameOrExt);
        if (rawSource == null || rawSource.isEmpty()) {
            return new FormatConfig(defaultTwoSpaces ? 2 : 4, false, true, 1);
        }

        String[] lines = rawSource.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        int tabIndentedLines = 0;
        int spaceIndentedLines = 0;
        int twoSpaceSteps = 0;
        int fourSpaceSteps = 0;
        int twoSpaceOddMultiples = 0;
        int fourSpaceMultiples = 0;
        int prevSpaces = 0;

        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("*")) {
                continue;
            }

            char firstChar = line.charAt(0);
            if (firstChar == '\t') {
                tabIndentedLines++;
                continue;
            }

            int spaces = 0;
            while (spaces < line.length() && line.charAt(spaces) == ' ') {
                spaces++;
            }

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
