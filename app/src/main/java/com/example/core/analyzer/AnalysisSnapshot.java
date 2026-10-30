package com.example.core.analyzer;

import java.util.Collections;
import java.util.List;

/**
 * Immutable snapshot of static Java code analysis for a single source buffer.
 * Responsibility: Aggregate extracted symbols, diagnostics, and structural metrics.
 */
public final class AnalysisSnapshot {
    private final String packageName;
    private final String primaryTypeName;
    private final List<CodeSymbol> symbols;
    private final List<CodeDiagnostic> diagnostics;
    private final int lineCount;
    private final int braceBalance;
    private final int parenBalance;

    public AnalysisSnapshot(
            String packageName,
            String primaryTypeName,
            List<CodeSymbol> symbols,
            List<CodeDiagnostic> diagnostics,
            int lineCount,
            int braceBalance,
            int parenBalance
    ) {
        this.packageName = packageName != null ? packageName : "";
        this.primaryTypeName = primaryTypeName != null ? primaryTypeName : "";
        this.symbols = symbols != null ? Collections.unmodifiableList(symbols) : Collections.emptyList();
        this.diagnostics = diagnostics != null ? Collections.unmodifiableList(diagnostics) : Collections.emptyList();
        this.lineCount = lineCount;
        this.braceBalance = braceBalance;
        this.parenBalance = parenBalance;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getPrimaryTypeName() {
        return primaryTypeName;
    }

    public List<CodeSymbol> getSymbols() {
        return symbols;
    }

    public List<CodeDiagnostic> getDiagnostics() {
        return diagnostics;
    }

    public int getLineCount() {
        return lineCount;
    }

    public int getBraceBalance() {
        return braceBalance;
    }

    public int getParenBalance() {
        return parenBalance;
    }

    public boolean isStructurallyValid() {
        for (CodeDiagnostic d : diagnostics) {
            if (d.getSeverity() == CodeDiagnostic.Severity.ERROR) {
                return false;
            }
        }
        return braceBalance == 0 && parenBalance == 0;
    }
}
