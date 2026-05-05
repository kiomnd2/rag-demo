package com.example.rag.trace;

import java.util.List;

/**
 * 한 번의 질의가 어떻게 처리됐는지를 기록한 trace.
 * - 단계별 소요 시간(ms)
 * - 검색된 Top-K 청크 (스니펫 + source + 유사도)
 * - 최종 프롬프트 (시스템 + 사용자)
 * - LLM 응답
 */
public record QueryTrace(
        String id,
        long timestamp,        // epoch millis
        String question,
        long retrievalMs,      // 임베딩 + 벡터 검색 합산
        long llmMs,            // ChatClient 호출
        long totalMs,
        List<RetrievedChunk> retrieved,
        String systemPrompt,
        String userPrompt,
        String answer,
        List<String> sources
) {
    public record RetrievedChunk(
            int rank,
            String source,
            Double distance,    // 코사인 거리(0에 가까울수록 유사)
            String snippet      // 앞 200자
    ) {}
}
