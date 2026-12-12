package dev.rootlens.rag;

/**
 * One method-level chunk of Java source. Citations stay aligned to a named
 * code unit: file path, symbol (ClassName.methodName), and line range.
 */
public record CodeChunk(String id, String path, String symbol,
                        int startLine, int endLine, String source) {

    public String citation() {
        return path + ":" + startLine + "-" + endLine + " (" + symbol + ")";
    }
}
