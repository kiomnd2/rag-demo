// =====================================
// RAG Demo · client-side interactions
// =====================================

const API = {
    ASK: "/api/rag/ask",
    INGEST: "/api/rag/ingest",
    DOCS: "/api/rag/documents",
    STATS: "/api/rag/stats",
    DEL: (src) => `/api/rag/documents/${encodeURIComponent(src)}`,
    TRACES: "/api/rag/traces",
    TRACE: (id) => `/api/rag/traces/${encodeURIComponent(id)}`,
};

// ----------- Chat -----------
const $messages = document.getElementById("messages");
const $askForm = document.getElementById("askForm");
const $question = document.getElementById("question");
const $askBtn = document.getElementById("askBtn");

function escapeHtml(s) {
    return String(s)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function appendMessage(role, text, sources) {
    const wrap = document.createElement("div");
    wrap.className = `msg msg-${role}`;

    const avatar = document.createElement("div");
    avatar.className = "avatar";
    avatar.textContent = role === "user" ? "🙂" : "🤖";

    const bubble = document.createElement("div");
    bubble.className = "bubble";
    bubble.innerHTML = escapeHtml(text);

    if (sources && sources.length) {
        const src = document.createElement("div");
        src.className = "sources";
        src.innerHTML =
            `<span class="sources-label">📎 출처:</span>` +
            sources.map((s) => `<span class="source-tag">${escapeHtml(s)}</span>`).join("");
        bubble.appendChild(src);
    }

    wrap.appendChild(avatar);
    wrap.appendChild(bubble);
    $messages.appendChild(wrap);
    $messages.scrollTop = $messages.scrollHeight;
    return wrap;
}

function appendLoading() {
    const wrap = document.createElement("div");
    wrap.className = "msg msg-assistant loading";
    wrap.innerHTML = `
        <div class="avatar">🤖</div>
        <div class="bubble">
            <div class="loading-dot"></div>
            <div class="loading-dot"></div>
            <div class="loading-dot"></div>
        </div>`;
    $messages.appendChild(wrap);
    $messages.scrollTop = $messages.scrollHeight;
    return wrap;
}

// auto-grow textarea
$question.addEventListener("input", () => {
    $question.style.height = "auto";
    $question.style.height = Math.min($question.scrollHeight, 160) + "px";
});

// Enter to submit, Shift+Enter for newline
$question.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        $askForm.requestSubmit();
    }
});

$askForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const q = $question.value.trim();
    if (!q) return;

    appendMessage("user", q);
    $question.value = "";
    $question.style.height = "auto";
    $askBtn.disabled = true;

    const loading = appendLoading();

    try {
        const res = await fetch(API.ASK, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ question: q }),
        });
        loading.remove();
        if (!res.ok) {
            const err = await res.text();
            appendMessage("assistant", `오류가 발생했습니다.\n${err}`);
            return;
        }
        const data = await res.json();
        appendMessage("assistant", data.answer || "(응답 없음)", data.sources);
        // 새 응답 수신 → trace 패널도 갱신 (열려 있지 않아도 카운트 표시는 갱신)
        refreshTraces();
    } catch (err) {
        loading.remove();
        appendMessage("assistant", `네트워크 오류: ${err.message}`);
    } finally {
        $askBtn.disabled = false;
        $question.focus();
    }
});

function clearHistory() {
    // Keep only the welcome message (first child)
    const welcome = $messages.querySelector(".welcome");
    $messages.innerHTML = "";
    if (welcome) $messages.appendChild(welcome);
}
window.clearHistory = clearHistory;

// ----------- Upload -----------
const $uploadForm = document.getElementById("uploadForm");
const $file = document.getElementById("file");
const $dropzone = document.getElementById("dropzone");
const $uploadBtn = document.getElementById("uploadBtn");
const $uploadStatus = document.getElementById("uploadStatus");

function setSelectedFile(file) {
    if (!file) {
        $dropzone.classList.remove("has-file");
        $dropzone.querySelector(".dropzone-text").innerHTML =
            "<strong>파일 선택</strong> 또는 끌어다 놓기";
        $uploadBtn.disabled = true;
        return;
    }
    $dropzone.classList.add("has-file");
    $dropzone.querySelector(".dropzone-text").innerHTML =
        `✅ <strong>${escapeHtml(file.name)}</strong>`;
    $dropzone.querySelector(".dropzone-sub").textContent =
        `${(file.size / 1024).toFixed(1)} KB`;
    $uploadBtn.disabled = false;
}

$file.addEventListener("change", (e) => setSelectedFile(e.target.files[0]));

["dragenter", "dragover"].forEach((ev) =>
    $dropzone.addEventListener(ev, (e) => {
        e.preventDefault();
        $dropzone.classList.add("drag");
    })
);
["dragleave", "drop"].forEach((ev) =>
    $dropzone.addEventListener(ev, (e) => {
        e.preventDefault();
        $dropzone.classList.remove("drag");
    })
);
$dropzone.addEventListener("drop", (e) => {
    const file = e.dataTransfer.files[0];
    if (file) {
        $file.files = e.dataTransfer.files;
        setSelectedFile(file);
    }
});

$uploadForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const file = $file.files[0];
    if (!file) return;

    $uploadBtn.disabled = true;
    $uploadStatus.className = "upload-status";
    $uploadStatus.textContent = "⏳ 인덱싱 중... (임베딩에 수십 초 걸릴 수 있습니다)";

    const fd = new FormData();
    fd.append("file", file);

    try {
        const res = await fetch(API.INGEST, { method: "POST", body: fd });
        if (!res.ok) {
            const err = await res.text();
            $uploadStatus.className = "upload-status err";
            $uploadStatus.textContent = `❌ 실패: ${err}`;
            return;
        }
        const data = await res.json();
        $uploadStatus.className = "upload-status ok";
        $uploadStatus.textContent = `✅ 완료: ${data.source} (${data.chunks} chunks)`;
        $file.value = "";
        setSelectedFile(null);
        await refreshDocs();
    } catch (err) {
        $uploadStatus.className = "upload-status err";
        $uploadStatus.textContent = `❌ 네트워크 오류: ${err.message}`;
    } finally {
        $uploadBtn.disabled = !$file.files[0];
    }
});

// ----------- Document monitoring -----------
async function refreshDocs() {
    try {
        const [docsRes, statsRes] = await Promise.all([
            fetch(API.DOCS),
            fetch(API.STATS),
        ]);
        const docs = await docsRes.json();
        const stats = await statsRes.json();

        document.getElementById("totalDocs").textContent = stats.documents ?? 0;
        document.getElementById("totalChunks").textContent = stats.chunks ?? 0;

        const $list = document.getElementById("docList");
        $list.innerHTML = "";
        if (!docs.length) {
            $list.innerHTML =
                '<li class="doc-empty">아직 인덱싱된 문서가 없습니다.</li>';
            return;
        }
        for (const d of docs) {
            const li = document.createElement("li");
            li.className = "doc-item";
            li.innerHTML = `
                <div class="doc-meta">
                    <div class="doc-name">${escapeHtml(d.source)}</div>
                    <div class="doc-sub">${d.chunks} chunks</div>
                </div>
                <button class="btn-icon" data-source="${escapeHtml(d.source)}" title="삭제">✕</button>
            `;
            li.querySelector(".btn-icon").addEventListener("click", (e) =>
                deleteDoc(e.currentTarget.dataset.source)
            );
            $list.appendChild(li);
        }
    } catch (err) {
        console.error("refreshDocs failed", err);
    }
}
window.refreshDocs = refreshDocs;

async function deleteDoc(source) {
    if (!confirm(`정말 "${source}" 의 모든 청크를 삭제할까요?`)) return;
    try {
        const res = await fetch(API.DEL(source), { method: "DELETE" });
        if (!res.ok) {
            alert("삭제 실패: " + (await res.text()));
            return;
        }
        await refreshDocs();
    } catch (err) {
        alert("삭제 실패: " + err.message);
    }
}
window.deleteDoc = deleteDoc;

// =====================================
// Trace Monitor Panel
// =====================================
const $tracePanel = document.getElementById("tracePanel");
const $traceList = document.getElementById("traceList");
const $traceDetail = document.getElementById("traceDetail");
const $traceCount = document.getElementById("traceCount");

let activeTraceId = null;
let cachedTraces = [];

function toggleTracePanel() {
    $tracePanel.classList.toggle("expanded");
    if ($tracePanel.classList.contains("expanded")) {
        refreshTraces();
    }
}
window.toggleTracePanel = toggleTracePanel;

function fmtTime(ts) {
    const d = new Date(ts);
    const hh = String(d.getHours()).padStart(2, "0");
    const mm = String(d.getMinutes()).padStart(2, "0");
    const ss = String(d.getSeconds()).padStart(2, "0");
    return `${hh}:${mm}:${ss}`;
}
function msClass(ms) {
    if (ms < 800) return "ms-fast";
    if (ms < 2500) return "ms-mid";
    return "ms-slow";
}

async function refreshTraces() {
    try {
        const res = await fetch(API.TRACES);
        const list = await res.json();
        cachedTraces = list;
        $traceCount.textContent = list.length;

        if (!list.length) {
            $traceList.innerHTML =
                '<li class="trace-empty">아직 질의 기록이 없습니다.<br/>위에서 질문을 던져 보세요.</li>';
            return;
        }
        $traceList.innerHTML = "";
        for (const t of list) {
            const li = document.createElement("li");
            li.className = "trace-list-item" + (t.id === activeTraceId ? " active" : "");
            li.dataset.id = t.id;
            li.innerHTML = `
                <div class="trace-row1">
                    <div class="trace-q">${escapeHtml(t.question)}</div>
                    <div class="trace-time">${fmtTime(t.timestamp)}</div>
                </div>
                <div class="trace-row2">
                    <span class="trace-pill ${msClass(t.totalMs)}">total ${t.totalMs}ms</span>
                    <span class="trace-pill">retrieval ${t.retrievalMs}ms</span>
                    <span class="trace-pill">llm ${t.llmMs}ms</span>
                    <span class="trace-pill">K=${t.topK}</span>
                </div>
            `;
            li.addEventListener("click", () => loadTrace(t.id));
            $traceList.appendChild(li);
        }
    } catch (err) {
        console.error("refreshTraces failed", err);
    }
}
window.refreshTraces = refreshTraces;

async function loadTrace(id) {
    activeTraceId = id;
    document.querySelectorAll(".trace-list-item").forEach((el) => {
        el.classList.toggle("active", el.dataset.id === id);
    });
    try {
        const res = await fetch(API.TRACE(id));
        if (!res.ok) {
            $traceDetail.innerHTML =
                '<div class="trace-detail-empty">trace를 찾을 수 없습니다.</div>';
            return;
        }
        const t = await res.json();
        renderTraceDetail(t);
    } catch (err) {
        $traceDetail.innerHTML =
            `<div class="trace-detail-empty">에러: ${escapeHtml(err.message)}</div>`;
    }
}

function renderTraceDetail(t) {
    const total = Math.max(t.totalMs, 1);
    const retrievalPct = Math.min(100, Math.round((t.retrievalMs / total) * 100));
    const llmPct = Math.min(100, Math.round((t.llmMs / total) * 100));
    const otherMs = Math.max(0, t.totalMs - t.retrievalMs - t.llmMs);

    const chunksHtml = (t.retrieved || [])
        .map((c) => `
            <div class="chunk-card">
                <div class="chunk-head">
                    <span class="chunk-rank">#${c.rank}</span>
                    <span class="chunk-source">${escapeHtml(c.source || "unknown")}</span>
                    <span class="chunk-distance">${c.distance == null ? "" : "dist=" + Number(c.distance).toFixed(4)}</span>
                </div>
                <div class="chunk-snippet">${escapeHtml(c.snippet || "")}</div>
            </div>`)
        .join("") || '<div class="trace-detail-empty">검색 결과가 비어 있습니다.</div>';

    $traceDetail.innerHTML = `
        <div class="trace-section">
            <div class="trace-section-head">📥 질문</div>
            <div class="trace-q-display">${escapeHtml(t.question)}</div>
        </div>

        <div class="trace-section">
            <div class="trace-section-head">⏱ 단계별 시간</div>
            <div class="steps">
                <div class="step-row">
                    <div class="step-label">Retrieval</div>
                    <div class="step-bar-wrap"><div class="step-bar" style="width: ${retrievalPct}%"></div></div>
                    <div class="step-ms">${t.retrievalMs}ms</div>
                </div>
                <div class="step-row">
                    <div class="step-label">LLM</div>
                    <div class="step-bar-wrap"><div class="step-bar llm" style="width: ${llmPct}%"></div></div>
                    <div class="step-ms">${t.llmMs}ms</div>
                </div>
                <div class="step-row">
                    <div class="step-label">Total</div>
                    <div class="step-bar-wrap"><div class="step-bar total" style="width: 100%"></div></div>
                    <div class="step-ms">${t.totalMs}ms</div>
                </div>
            </div>
            <div style="font-size:10.5px; color:#94A3B8; margin-top:4px;">
                ※ 그 외 오버헤드: ${otherMs}ms (컨텍스트 합성, 직렬화 등)
            </div>
        </div>

        <div class="trace-section">
            <div class="trace-section-head">📚 검색된 청크 (Top-${(t.retrieved||[]).length})</div>
            <div class="chunks">${chunksHtml}</div>
        </div>

        <div class="trace-section">
            <div class="trace-section-head">🛡 시스템 프롬프트</div>
            <div class="trace-code system">${escapeHtml(t.systemPrompt || "")}</div>
        </div>

        <div class="trace-section">
            <div class="trace-section-head">📨 사용자 프롬프트 (LLM에 전달)</div>
            <div class="trace-code user">${escapeHtml(t.userPrompt || "")}</div>
        </div>

        <div class="trace-section">
            <div class="trace-section-head">✅ LLM 응답</div>
            <div class="trace-code answer">${escapeHtml(t.answer || "")}</div>
        </div>
    `;
    $traceDetail.scrollTop = 0;
}

async function clearTraces() {
    if (!confirm("모든 trace 기록을 삭제할까요?")) return;
    try {
        await fetch(API.TRACES, { method: "DELETE" });
        activeTraceId = null;
        $traceDetail.innerHTML =
            '<div class="trace-detail-empty">좌측에서 질의를 선택하면 단계별 trace가 여기 표시됩니다.</div>';
        await refreshTraces();
    } catch (err) {
        alert("삭제 실패: " + err.message);
    }
}
window.clearTraces = clearTraces;

// initial
$question.focus();
refreshTraces();
