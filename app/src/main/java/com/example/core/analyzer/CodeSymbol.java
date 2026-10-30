package com.example.core.analyzer;

/**
 * Immutable representation of a structural symbol discovered in Java source code.
 * Responsibility: Carry structural metadata (kind, name, signature, type, line) only.
 */
public final class CodeSymbol {

    public enum Kind {
        PACKAGE,
        IMPORT,
        CLASS,
        INTERFACE,
        ENUM,
        METHOD,
        FIELD
    }

    private final Kind kind;
    private final String name;
    private final String signature;
    private final String returnOrFieldType;
    private final String visibility;
    private final int lineNumber;

    public CodeSymbol(
            Kind kind,
            String name,
            String signature,
            String returnOrFieldType,
            String visibility,
            int lineNumber
    ) {
        this.kind = kind;
        this.name = name;
        this.signature = signature;
        this.returnOrFieldType = returnOrFieldType;
        this.visibility = visibility;
        this.lineNumber = lineNumber;
    }

    public Kind getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getSignature() {
        return signature;
    }

    public String getReturnOrFieldType() {
        return returnOrFieldType;
    }

    public String getVisibility() {
        return visibility;
    }

    public int getLineNumber() {
        return lineNumber;
    }
}
