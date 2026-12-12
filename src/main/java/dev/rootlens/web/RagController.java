package dev.rootlens.web;

import dev.rootlens.rag.CodeChunk;
import dev.rootlens.rag.HybridRetriever.Passage;
import dev.rootlens.rag.HybridRetriever.Result;
import dev.rootlens.rag.RagIndexService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** RAG index inspection and question answering, per the submission's API. */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    public record AskRequest(String question) {
    }

    public record PassageView(String symbol, String citation, double fusedScore,
                              double bm25Score, double cosineScore, String source) {
        static PassageView of(Passage passage) {
            return new PassageView(passage.chunk().symbol(), passage.citation(),
                    passage.fusedScore(), passage.bm25Score(), passage.cosineScore(),
                    passage.chunk().source());
        }
    }

    public record AskResponse(String mode, String question, List<PassageView> passages) {
    }

    public record ChunkView(int index, String symbol, String path,
                            int startLine, int endLine, String citation) {
    }

    private final RagIndexService ragIndex;
    private final DevAccess devAccess;

    public RagController(RagIndexService ragIndex, DevAccess devAccess) {
        this.ragIndex = ragIndex;
        this.devAccess = devAccess;
    }

    @GetMapping("/status")
    public RagIndexService.Status status() {
        return ragIndex.status();
    }

    @PostMapping("/reindex")
    public RagIndexService.Status reindex(
            @RequestHeader(value = "X-Dev-Token", required = false) String token) {
        devAccess.require(token);
        return ragIndex.reindex();
    }

    @GetMapping("/index")
    public Map<String, Object> index() {
        RagIndexService.Status status = ragIndex.status();
        return Map.of(
                "chunkCount", status.chunkCount(),
                "vectorStore", status.vectorStore(),
                "embeddingModel", status.embeddingModel(),
                "vectorAvailable", status.vectorAvailable(),
                "lastIndexedEpochMs", status.lastIndexedEpochMs(),
                "fusion", "45% BM25 / 55% cosine, top-30 candidates each, up to 4 passages");
    }

    @GetMapping("/chunks")
    public List<ChunkView> chunks() {
        List<CodeChunk> chunks = ragIndex.chunks();
        java.util.List<ChunkView> views = new java.util.ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            CodeChunk c = chunks.get(i);
            views.add(new ChunkView(i, c.symbol(), c.path(),
                    c.startLine(), c.endLine(), c.citation()));
        }
        return views;
    }

    @GetMapping("/chunks/{index}/embedding")
    public Map<String, Object> embedding(@PathVariable int index) {
        List<CodeChunk> chunks = ragIndex.chunks();
        if (index < 0 || index >= chunks.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No chunk at index " + index);
        }
        CodeChunk chunk = chunks.get(index);
        double[] vector = ragIndex.embeddingFor(chunk);
        double norm = Math.sqrt(Arrays.stream(vector).map(v -> v * v).sum());
        return Map.of(
                "index", index,
                "symbol", chunk.symbol(),
                "citation", chunk.citation(),
                "dimensions", vector.length,
                "norm", norm,
                "firstValues", Arrays.copyOf(vector, Math.min(12, vector.length)));
    }

    @PostMapping("/ask")
    public AskResponse ask(@RequestBody AskRequest request) {
        if (request.question() == null || request.question().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question is required");
        }
        Result result = ragIndex.retrieve(request.question(), 4);
        return new AskResponse(result.mode().name(), request.question(),
                result.passages().stream().map(PassageView::of).toList());
    }
}
