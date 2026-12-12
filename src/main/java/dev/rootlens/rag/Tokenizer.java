package dev.rootlens.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Shared tokenizer for indexing and querying: camelCase splitting, lower
 * casing, stopword removal, and light suffix stemming. The stopword and
 * stemming lessons come from DocLens Step 2, where shared words drowned
 * scores and "report" never matched "reported".
 */
public final class Tokenizer {

    private static final Set<String> STOPWORDS = Set.of(
            "the", "a", "an", "and", "or", "of", "to", "in", "is", "are", "was",
            "were", "be", "been", "for", "on", "with", "as", "at", "by", "it",
            "this", "that", "from", "not", "no", "if", "else", "return", "new",
            "public", "private", "protected", "static", "final", "void", "class");

    private Tokenizer() {
    }

    public static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        String spaced = text
                .replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2");
        for (String raw : spaced.toLowerCase().split("[^a-z0-9]+")) {
            if (raw.length() < 2 || STOPWORDS.contains(raw)) {
                continue;
            }
            tokens.add(stem(raw));
        }
        return tokens;
    }

    /** Light suffix stemmer: enough for report/reported, charge/charged. */
    static String stem(String token) {
        if (token.length() > 5 && token.endsWith("ing")) {
            return token.substring(0, token.length() - 3);
        }
        if (token.length() > 4 && token.endsWith("ed")) {
            return token.substring(0, token.length() - 2);
        }
        if (token.length() > 4 && token.endsWith("es")) {
            return token.substring(0, token.length() - 2);
        }
        if (token.length() > 3 && token.endsWith("s") && !token.endsWith("ss")) {
            token = token.substring(0, token.length() - 1);
        }
        // capture/captured must meet: "captured" -> "captur" above, so
        // "capture" -> "captur" here. Consistency matters, not linguistics.
        if (token.length() > 4 && token.endsWith("e")) {
            token = token.substring(0, token.length() - 1);
        }
        return token;
    }
}
