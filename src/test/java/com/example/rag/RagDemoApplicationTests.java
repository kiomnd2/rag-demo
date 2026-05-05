package com.example.rag;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        // 테스트에서는 실제 Gemini/PG 호출을 막기 위해 주요 자동구성을 비활성화하는 것을 권장.
        // 여기서는 단순 컨텍스트 로딩 테스트만 둔다.
        "spring.autoconfigure.exclude=" +
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
                "org.springframework.ai.autoconfigure.openai.OpenAiAutoConfiguration," +
                "org.springframework.ai.autoconfigure.vectorstore.pgvector.PgVectorStoreAutoConfiguration"
})
class RagDemoApplicationTests {

    @Test
    void contextLoads() {
        // smoke test
    }
}
