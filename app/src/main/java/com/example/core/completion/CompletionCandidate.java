package com.example.core.completion;

/**
 * Immutable code completion candidate item.
 * Responsibility: Represent a ranked completion suggestion, its text insertion payload,
 * and an optional fully-qualified class name (FQCN) for automatic import injection.
 */
public final class CompletionCandidate implements Comparable<CompletionCandidate> {
    private final String label;
    private final String insertText;
    private final String detailSignature;
    private final String typeBadge;
    private final SuggestionKind kind;
    private final int cursorOffsetFromEnd;
    private final int score;
    private final String requiredImportFqcn;

    public CompletionCandidate(
            String label,
            String insertText,
            String detailSignature,
            String typeBadge,
            SuggestionKind kind,
            int cursorOffsetFromEnd,
            int score
    ) {
        this(label, insertText, detailSignature, typeBadge, kind, cursorOffsetFromEnd, score, "");
    }

    public CompletionCandidate(
            String label,
            String insertText,
            String detailSignature,
            String typeBadge,
            SuggestionKind kind,
            int cursorOffsetFromEnd,
            int score,
            String requiredImportFqcn
    ) {
        this.label = label != null ? label : "";
        this.insertText = insertText != null ? insertText : "";
        this.detailSignature = detailSignature != null ? detailSignature : "";
        this.typeBadge = typeBadge != null ? typeBadge : "";
        this.kind = kind != null ? kind : SuggestionKind.CLASS_TYPE;
        this.cursorOffsetFromEnd = cursorOffsetFromEnd;
        this.score = score;
        this.requiredImportFqcn = requiredImportFqcn != null ? requiredImportFqcn.trim() : "";
    }

    public String getLabel() {
        return label;
    }

    public String getInsertText() {
        return insertText;
    }

    public String getDetailSignature() {
        return detailSignature;
    }

    public String getTypeBadge() {
        return typeBadge;
    }

    public SuggestionKind getKind() {
        return kind;
    }

    public int getCursorOffsetFromEnd() {
        return cursorOffsetFromEnd;
    }

    public int getScore() {
        return score;
    }

    public String getRequiredImportFqcn() {
        return requiredImportFqcn;
    }

    public boolean hasRequiredImport() {
        return !requiredImportFqcn.isEmpty();
    }

    @Override
    public int compareTo(CompletionCandidate other) {
        int scoreCmp = Integer.compare(other.score, this.score);
        if (scoreCmp != 0) {
            return scoreCmp;
        }
        return this.label.compareToIgnoreCase(other.label);
    }
}
