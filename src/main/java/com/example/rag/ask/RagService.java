package com.example.rag.ask;

import com.example.rag.config.RagConfig;
import com.example.rag.dto.AskResponse;
import com.example.rag.trace.QueryTrace;
import com.example.rag.trace.QueryTraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 질의(Query) 파이프라인.
 * <p>
 * 1) VectorStore 에서 Top-K 청크 검색 → 2) 컨텍스트 포맷팅 →
 * 3) ChatClient(시스템 프롬프트 + 사용자 프롬프트) 로 LLM 호출 →
 * 4) 답변 + 출처 + 단계별 trace 반환
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private final VectorStore vectorStore;
    private final ChatClient chatClient;
    private final QueryTraceStore traceStore;

    public RagService(VectorStore vectorStore,
                      ChatClient ragChatClient,
                      QueryTraceStore traceStore) {
        this.vectorStore = vectorStore;
        this.chatClient = ragChatClient;
        this.traceStore = traceStore;
    }

    public AskResponse ask(String question) {
        long t0 = System.nanoTime();
        log.debug("ask: {}", question);

        // 1) 벡터 유사도 검색 (임베딩 + ANN 검색)
        long tRetrieval = System.nanoTime();
        List<Document> hits = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(question)
                        .topK(5)
                        .similarityThreshold(0.5)
                        .build()
        );
        long retrievalMs = nsToMs(System.nanoTime() - tRetrieval);

        if (hits == null) hits = List.of();
        List<Document> finalHits = hits;

        // 2) 컨텍스트 직렬화
        String context = IntStream.range(0, finalHits.size())
                .mapToObj(i -> "[#%d] %s".formatted(i + 1, finalHits.get(i).getText()))
                .reduce((a, b) -> a + "\n\n" + b)
                .orElse("(관련 자료 없음)");

        String userPrompt = """
                [근거]
                %s

                [질문]
                %s
                """.formatted(context, question);

        // 3) LLM 호출
        String answer;
        long llmMs;
        if (hits.isEmpty()) {
            answer = "제공된 자료에서 찾을 수 없습니다.";
            llmMs = 0;
        } else {
            long tLlm = System.nanoTime();
            answer = chatClient.prompt().user(userPrompt).call().content();
            llmMs = nsToMs(System.nanoTime() - tLlm);
        }

        // 4) 출처 + trace 기록
        List<String> sources = hits.stream()
                .map(d -> String.valueOf(d.getMetadata().getOrDefault("source", "unknown")))
                .distinct()
                .toList();

        long totalMs = nsToMs(System.nanoTime() - t0);
        traceStore.add(buildTrace(question, retrievalMs, llmMs, totalMs, hits, userPrompt, answer, sources));

        return new AskResponse(answer, sources);
    }

    private QueryTrace buildTrace(String question, long retrievalMs, long llmMs, long totalMs,
                                  List<Document> hits, String userPrompt, String answer,
                                  List<String> sources) {
        List<QueryTrace.RetrievedChunk> chunks = new ArrayList<>();
        for (int i = 0; i < hits.size(); i++) {
            Document d = hits.get(i);
            String text = d.getText() == null ? "" : d.getText();
            String snippet = text.length() > 220 ? text.substring(0, 220) + "..." : text;
            Object dist = d.getMetadata().get("distance");
            Double distance = (dist instanceof Number num) ? num.doubleValue() : null;
            String src = String.valueOf(d.getMetadata().getOrDefault("source", "unknown"));
            chunks.add(new QueryTrace.RetrievedChunk(i + 1, src, distance, snippet));
        }
        return new QueryTrace(
                traceStore.nextId(),
                System.currentTimeMillis(),
                question,
                retrievalMs, llmMs, totalMs,
                chunks,
                RagConfig.SYSTEM_PROMPT.trim(),
                userPrompt,
                answer,
                sources
        );
    }

    private static long nsToMs(long ns) {
        return Math.round(ns / 1_000_000.0);
    }
}
