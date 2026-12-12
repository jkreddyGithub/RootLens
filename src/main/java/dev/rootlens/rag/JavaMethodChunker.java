package dev.rootlens.rag;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Splits Java source into method-level chunks.
 *
 * Detection is a signature pattern plus brace matching, as in the RootLens
 * submission. Known limit (named in the Dec 11 review): regex chunking is
 * fragile versus a real Java parser — annotations, generics, and nested
 * classes can confuse it. It is deterministic and citation-exact for the
 * code in this repository, which is what the demo needs.
 *
 * A method's preceding Javadoc/comment block is included in its chunk so
 * retrieval sees the documented intent, not just the code.
 */
@Component
public class JavaMethodChunker {

    // public/private/protected [static|final|synchronized]* ReturnType name(args) [throws ...] {
    private static final Pattern METHOD_SIGNATURE = Pattern.compile(
            "^\\s*(?:public|private|protected)\\s+"
                    + "(?:static\\s+|final\\s+|synchronized\\s+)*"
                    + "[\\w<>\\[\\].,?]+\\s+"
                    + "(\\w+)\\s*\\([^;{}]*\\)\\s*"
                    + "(?:throws[\\w\\s,.]+)?\\{\\s*$");

    private static final Pattern CLASS_DECLARATION = Pattern.compile(
            "^\\s*(?:public\\s+|final\\s+|abstract\\s+)*(?:class|record|interface|enum)\\s+(\\w+)");

    /** Chunks every .java file under root, in sorted path order. */
    public List<CodeChunk> chunkTree(Path root) {
        List<CodeChunk> chunks = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
            for (Path file : files) {
                chunks.addAll(chunkFile(root, file));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to scan source tree " + root, e);
        }
        return chunks;
    }

    public List<CodeChunk> chunkFile(Path root, Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + file, e);
        }
        String relativePath = root.relativize(file).toString().replace('\\', '/');
        String className = classNameOf(lines, file);
        List<CodeChunk> chunks = new ArrayList<>();

        int i = 0;
        while (i < lines.size()) {
            Matcher matcher = METHOD_SIGNATURE.matcher(lines.get(i));
            if (!matcher.matches()) {
                i++;
                continue;
            }
            String methodName = matcher.group(1);
            int start = commentStart(lines, i);
            int end = methodEnd(lines, i);
            String source = String.join("\n", lines.subList(start, end + 1));
            String symbol = className + "." + methodName;
            chunks.add(new CodeChunk(
                    relativePath + "#" + symbol + "#" + (i + 1),
                    relativePath, symbol, start + 1, end + 1, source));
            i = end + 1;
        }
        return chunks;
    }

    private String classNameOf(List<String> lines, Path file) {
        for (String line : lines) {
            Matcher matcher = CLASS_DECLARATION.matcher(line);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - ".java".length());
    }

    /** Walks up over a directly preceding Javadoc or line-comment block. */
    private int commentStart(List<String> lines, int signatureLine) {
        int start = signatureLine;
        int j = signatureLine - 1;
        while (j >= 0) {
            String trimmed = lines.get(j).trim();
            if (trimmed.startsWith("*") || trimmed.startsWith("/*") || trimmed.startsWith("//")) {
                start = j;
                j--;
            } else if (trimmed.startsWith("@")) {
                start = j;
                j--;
            } else {
                break;
            }
        }
        return start;
    }

    /** Brace matching from the signature line to the method's closing brace. */
    private int methodEnd(List<String> lines, int signatureLine) {
        int depth = 0;
        for (int i = signatureLine; i < lines.size(); i++) {
            String line = stripStringsAndComments(lines.get(i));
            for (char c : line.toCharArray()) {
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        return i;
                    }
                }
            }
        }
        return lines.size() - 1;
    }

    private String stripStringsAndComments(String line) {
        String noStrings = line.replaceAll("\"(?:\\\\.|[^\"\\\\])*\"", "\"\"");
        int comment = noStrings.indexOf("//");
        return comment >= 0 ? noStrings.substring(0, comment) : noStrings;
    }
}
