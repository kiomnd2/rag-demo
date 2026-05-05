package com.example.rag.ask;

import com.example.rag.dto.AskRequest;
import com.example.rag.dto.AskResponse;
import com.example.rag.ingest.IngestionService;
import com.example.rag.monitor.DocumentRepository;
import com.example.rag.trace.QueryTrace;
import com.example.rag.trace.QueryTraceStore;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final IngestionService ingestionService;
    private final RagService ragService;
    private final DocumentRepository documents;
    private final QueryTraceStore traceStore;

    public RagController(IngestionService ingestionService,
                         RagService ragService,
                         DocumentRepository documents,
                         QueryTraceStore traceStore) {
        this.ingestionService = ingestionService;
        this.ragService = ragService;
        this.documents = documents;
        this.traceStore = traceStore;
    }

    /**
     * 단일 파일 업로드 → 인덱싱.
     * 사용 예: curl -F "file=@manual.pdf" http://localhost:8080/api/rag/ingest
     */
    @PostMapping(value = "/ingest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> ingest(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            return Map.of("error", "empty file");
        }
        var resource = new InputStreamResource(file.getInputStream()) {
            @Override
            public String getFilename() {
                return file.getOriginalFilename();
            }
            @Override
            public long contentLength() {
                return file.getSize();
            }
        };
        int chunks = ingestionService.ingest(resource, file.getOriginalFilename());
        return Map.of(
                "chunks", chunks,
                "source", file.getOriginalFilename(),
                "size", file.getSize()
        );
    }

    /**
     * 질의 → RAG 응답.
     * 사용 예:
     *   curl -X POST http://localhost:8080/api/rag/ask \
     *        -H 'Content-Type: application/json' \
     *        -d '{"question":"휴가 신청은 며칠 전에 해야 하나요?"}'
     */
    @PostMapping(value = "/ask",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public AskResponse ask(@Valid @RequestBody AskRequest req) {
        return ragService.ask(req.question());
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    /** 인덱싱된 문서 목록 (UI 모니터링용) */
    @GetMapping("/documents")
    public List<DocumentRepository.DocumentSummary> documents() {
        return documents.listDocuments();
    }

    /** 전체 통계 (총 문서 수 / 총 청크 수) */
    @GetMapping("/stats")
    public Map<String, Number> stats() {
        return documents.stats();
    }

    /** 특정 source 문서 일괄 삭제 */
    @DeleteMapping("/documents/{source}")
    public Map<String, Object> delete(@PathVariable String source) {
        int removed = documents.deleteBySource(source);
        return Map.of("source", source, "removedChunks", removed);
    }

    // =================== TRACES ===================

    /** 최근 질의 trace 목록 (요약). 가벼운 응답을 위해 청크 본문은 제외. */
    @GetMapping("/traces")
    public List<Map<String, Object>> traces() {
        return traceStore.all().stream()
                .map(t -> Map.<String, Object>of(
                        "id", t.id(),
                        "timestamp", t.timestamp(),
                        "question", t.question(),
                        "retrievalMs", t.retrievalMs(),
                        "llmMs", t.llmMs(),
                        "totalMs", t.totalMs(),
                        "topK", t.retrieved().size(),
                        "sources", t.sources()
                ))
                .toList();
    }

    /** 특정 trace 의 전체 내용 (검색된 청크, 프롬프트, 응답) */
    @GetMapping("/traces/{id}")
    public ResponseEntity<QueryTrace> trace(@PathVariable String id) {
        return traceStore.byId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** trace 전체 비우기 */
    @DeleteMapping("/traces")
    public Map<String, Object> clearTraces() {
        int n = traceStore.size();
        traceStore.clear();
        return Map.of("cleared", n);
    }
}
