package com.example.rag.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 응답을 위한 ChatClient 빈을 정의한다.
 * - 시스템 프롬프트는 "근거(컨텍스트)에만 의존" 정책을 강제한다.
 * - SimpleLoggerAdvisor 로 요청/응답을 로깅한다.
 */
@Configuration
public class RagConfig {

    /**
     * RAG 시스템 프롬프트.
     * trace 모니터링 화면에서도 그대로 노출되므로 public 으로 둔다.
     */
    public static final String SYSTEM_PROMPT = """
            당신은 사내 문서 기반 Q&A 어시스턴트입니다.
            반드시 [근거] 섹션의 내용만 사용해 한국어로 답하세요.
            근거에 없는 내용은 "제공된 자료에서 찾을 수 없습니다." 라고만 답합니다.
            답변 끝에는 사용한 근거를 [#1], [#2] 형태로 인용합니다.
            추측, 일반 상식, 모델이 학습한 외부 지식은 사용하지 마세요.
            """;

    @Bean
    public ChatClient ragChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(new SimpleLoggerAdvisor())
                .build();
    }
}
