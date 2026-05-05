# rag-demo

Spring Boot 3 + Spring AI 1.0 + PGVector 기반의 최소 RAG 데모.

## 기능

### Web UI (`/`)
- 채팅형 질의응답 + 답변에 출처(`[#1]`, `[#2]`) 자동 부착
- 드래그앤드롭 파일 업로드 → 실시간 인덱싱 상태
- 인덱싱된 문서 목록 / 청크 수 / 개별 삭제
- 상단 상태 바 (총 문서 수 · 총 청크 수)
- **하단 질의 모니터링 패널**: 최근 50건 trace 목록 + 클릭 시 단계별 상세
  - Retrieval / LLM / Total 단계별 소요 시간 막대 그래프
  - 검색된 Top-K 청크 (rank · source · 코사인 거리 · 본문 스니펫)
  - 시스템 프롬프트 / 사용자 프롬프트 / LLM 응답 원문

### REST API
- `POST /api/rag/ingest`  — 파일 업로드 → 청킹 → 임베딩 → PGVector 저장
- `POST /api/rag/ask`     — 질문 → 벡터 검색 → LLM 호출 → 답변 + 출처
- `GET  /api/rag/documents` — 인덱싱된 문서 목록
- `GET  /api/rag/stats`     — 총 문서 수 / 총 청크 수
- `DELETE /api/rag/documents/{source}` — 특정 source 문서 일괄 삭제
- `GET  /api/rag/traces`    — 최근 질의 trace 목록 (요약)
- `GET  /api/rag/traces/{id}` — 특정 trace 상세 (검색 청크, 프롬프트, 응답)
- `DELETE /api/rag/traces`  — trace 기록 전체 삭제
- `GET  /api/rag/health`  — 헬스체크

## 기술 스택

| 항목         | 사용                                              |
|--------------|---------------------------------------------------|
| Java         | 21                                                |
| Spring Boot  | 3.3.x                                             |
| Spring AI    | 1.0.0 (BOM, OpenAI-compatible 엔드포인트로 사용)   |
| LLM          | Google **Gemini 2.0 Flash** (무료 티어)            |
| Embedding    | Google **text-embedding-004** (768d, 무료 티어)    |
| Vector DB    | PostgreSQL + `pgvector` (HNSW, COSINE, 768d)      |
| Build        | Maven                                             |

> Spring AI는 Google AI의 [OpenAI-compatible 엔드포인트](https://ai.google.dev/gemini-api/docs/openai)
> (`https://generativelanguage.googleapis.com/v1beta/openai`)를 통해
> 별도 starter 추가 없이 Gemini 모델을 사용한다.

## 사전 준비

1. JDK 21
2. Docker (PGVector 컨테이너용)
3. **Gemini API Key** — [Google AI Studio](https://aistudio.google.com/apikey)에서 무료로 발급

## 실행 절차

### 1) PostgreSQL + pgvector 기동

```bash
docker compose up -d
```

스키마(테이블)는 첫 실행 시 Spring AI가 `initialize-schema: true` 옵션으로 자동 생성한다.

### 2) 환경변수 설정

```bash
# macOS / Linux
export GEMINI_API_KEY=AIza...

# Windows (PowerShell)
$env:GEMINI_API_KEY="AIza..."

# Windows (cmd)
set GEMINI_API_KEY=AIza...
```

> ⚠️ API 키를 깃에 커밋하지 마세요. `application.yml`은 `${GEMINI_API_KEY}` 만 참조하므로
> 키 자체는 환경변수/Secret Manager에서만 다루는 것을 권장합니다.

### 3) 애플리케이션 실행

```bash
./mvnw spring-boot:run
```

또는 IDE에서 `RagDemoApplication` 실행.

### 4) Web UI 사용 (가장 쉬움)

브라우저에서 [http://localhost:8080](http://localhost:8080) 접속.

- 좌측 사이드바에서 PDF/DOCX 등 파일을 끌어다 놓고 "인덱싱 시작"
- 우측 채팅창에서 질문 입력 → 답변 + 출처 확인
- 좌측에서 인덱싱된 문서 목록 / 청크 수 모니터링 / 개별 삭제 가능

### 5) (선택) curl 로 직접 호출

```bash
# 인덱싱
curl -F "file=@./manual.pdf" http://localhost:8080/api/rag/ingest
# {"chunks":42,"source":"manual.pdf","size":182331}

# 질의
curl -X POST http://localhost:8080/api/rag/ask \
     -H 'Content-Type: application/json' \
     -d '{"question":"휴가 신청은 며칠 전에 해야 하나요?"}'
```

지원 포맷: PDF / DOCX / HWP / TXT / HTML 등 Apache Tika가 처리 가능한 모든 포맷.

응답 예:

```json
{
  "answer": "휴가는 사용 7일 전까지 신청해야 합니다... [#1]",
  "sources": ["manual.pdf"]
}
```

## 패키지 구조

```
com.example.rag
├── RagDemoApplication        # @SpringBootApplication
├── config.RagConfig          # ChatClient 빈, 시스템 프롬프트
├── ingest.IngestionService   # Tika → 청킹 → 임베딩 → PGVector
├── ask.RagService            # 벡터 검색 + LLM 호출
├── ask.RagController         # /api/rag/* REST API
├── monitor.DocumentRepository # vector_store JdbcTemplate 모니터링
├── trace.QueryTrace          # 단계별 trace 데이터 모델
├── trace.QueryTraceStore     # 메모리 ring buffer (최근 50건)
├── ui.UiController           # "/" Thymeleaf 화면
└── dto.{AskRequest,AskResponse}

src/main/resources/
├── templates/index.html      # Thymeleaf 메인 화면
├── static/css/app.css
├── static/js/app.js
└── application.yml
```

## RAG 동작 흐름

```
[Client] -POST /ask {question}- ▶ RagController
                                 ▼
                              RagService
                                 ▼ similaritySearch (top-K=5)
                              PGVector (pgvector / HNSW)
                                 ▼ Top-K Documents
                              컨텍스트 합성 [#1] [#2] …
                                 ▼ ChatClient.prompt().call()
                              Gemini Chat (gemini-2.0-flash, OpenAI-compat)
                                 ▼ answer
                              AskResponse(answer, sources)
                                 ▼
[Client] ◀ JSON
```

## 튜닝 포인트

- `TokenTextSplitter(800, 150, ...)` : chunkSize / overlap
- `SearchRequest.topK(5).similarityThreshold(0.5)` : 검색 폭/품질
- `RagConfig.SYSTEM_PROMPT` : 답변 스타일 / 출처 인용 규칙
- `application.yml > spring.ai.openai.chat.options.temperature` : 응답 창의성

## 다음 단계

- Hybrid Search (BM25 + 벡터)
- Reranker 도입 (e.g. bge-reranker, cohere-rerank)
- 메타데이터 권한 필터 (`SearchRequest.filterExpression(...)`)
- Function Calling 기반 Agentic RAG 확장
- Ragas / TruLens 로 평가 자동화

---

## 임베딩 모델/차원 변경 시 주의 (마이그레이션)

이 프로젝트는 처음 OpenAI `text-embedding-3-small` (1536차원)으로 만들었다가
Gemini `text-embedding-004` (768차원)로 바꿨다.
**임베딩 차원이 바뀌면 PGVector 테이블의 `vector(N)` 컬럼 정의 자체가 달라지므로**,
기존 `vector_store` 테이블은 새 임베딩과 호환되지 않는다. 새로 시작하는 게 가장 깨끗하다.

```bash
# 가장 쉬운 방법: 컨테이너 + 볼륨 통째로 날리고 재기동
docker compose down -v
docker compose up -d

# 또는 컨테이너는 살리고 테이블만 삭제 (pgvector 컨테이너에 접속해서)
docker exec -it rag-pgvector psql -U rag -d ragdb -c "DROP TABLE IF EXISTS vector_store;"
```

이후 앱을 재기동하면 `initialize-schema: true` 옵션으로 768차원 새 테이블을 자동 생성한다.
물론 기존 인덱싱된 문서들은 사라지므로 다시 업로드하면 된다.

## 보안 노트

API 키가 (개발 중 어디든) 노출되었다면 즉시
[Google AI Studio](https://aistudio.google.com/apikey)에서 키를 회전(rotate)하세요.
이 저장소의 `.gitignore`는 `.env`를 제외 처리합니다.
