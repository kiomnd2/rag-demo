package com.example.rag.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 인덱싱(Ingestion) 파이프라인.
 * <p>
 * Resource → Tika로 텍스트 추출 → TokenTextSplitter로 청킹 →
 * VectorStore.add(...) 가 내부적으로 임베딩 + PGVector 저장 까지 처리한다.
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final VectorStore vectorStore;

    public IngestionService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    /**
     * 업로드된 단일 리소스를 인덱싱한다.
     *
     * @param resource   업로드 파일 (PDF/DOCX/HWP/TXT 등 Tika가 지원하는 포맷)
     * @param sourceName 출처 표시용 이름 (보통 파일명)
     * @return 저장된 청크 수
     */
    public int ingest(Resource resource, String sourceName) {
        log.info("Ingest start: source={}", sourceName);

        // 1) Tika 로 다양한 포맷의 문서를 텍스트로 변환
        var reader = new TikaDocumentReader(resource);
        List<Document> raw = reader.get();

        // 2) 메타데이터(출처 등) 부착
        Map<String, Object> meta = new HashMap<>();
        meta.put("source", sourceName);
        meta.put("ingestedAt", System.currentTimeMillis());
        raw.forEach(d -> d.getMetadata().putAll(meta));

        // 3) 토큰 기반 청킹 (chunkSize=800, overlap=150)
        var splitter = new TokenTextSplitter(800, 150, 5, 10000, true);
        List<Document> chunks = splitter.apply(raw);

        // 4) 임베딩 + 저장 (Spring AI 자동 처리)
        vectorStore.add(chunks);

        log.info("Ingest done: source={}, chunks={}", sourceName, chunks.size());
        return chunks.size();
    }
}
