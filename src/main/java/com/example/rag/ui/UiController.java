package com.example.rag.ui;

import com.example.rag.monitor.DocumentRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Thymeleaf로 렌더링되는 RAG 데모 UI.
 * - "/" : 메인 화면 (채팅 + 업로드 + 문서 모니터링)
 */
@Controller
public class UiController {

    private final DocumentRepository documents;

    public UiController(DocumentRepository documents) {
        this.documents = documents;
    }

    @GetMapping("/")
    public String index(Model model) {
        var stats = safeStats();
        model.addAttribute("documents", safeList());
        model.addAttribute("totalDocs", stats.get("documents"));
        model.addAttribute("totalChunks", stats.get("chunks"));
        return "index";
    }

    private java.util.List<DocumentRepository.DocumentSummary> safeList() {
        try {
            return documents.listDocuments();
        } catch (Exception e) {
            // 첫 실행 시 vector_store 테이블이 아직 없을 수 있음 → 빈 목록 반환
            return java.util.List.of();
        }
    }

    private java.util.Map<String, Number> safeStats() {
        try {
            return documents.stats();
        } catch (Exception e) {
            return java.util.Map.of("documents", 0L, "chunks", 0L);
        }
    }
}
