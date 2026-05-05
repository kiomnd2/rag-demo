package com.example.rag.trace;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 메모리 ring buffer 형태의 trace 저장소.
 * <p>
 * 운영 환경이라면 Redis / Postgres / OpenTelemetry 로 보내야 하지만,
 * 데모 목적으로는 최근 N건만 메모리에 들고 있는 것으로 충분하다.
 */
@Component
public class QueryTraceStore {

    private static final int CAPACITY = 50;

    private final ConcurrentLinkedDeque<QueryTrace> traces = new ConcurrentLinkedDeque<>();
    private final AtomicInteger seq = new AtomicInteger();

    public String nextId() {
        return Long.toString(System.currentTimeMillis(), 36) + "-" + seq.incrementAndGet();
    }

    public void add(QueryTrace trace) {
        traces.addFirst(trace);
        while (traces.size() > CAPACITY) {
            traces.pollLast();
        }
    }

    /** 최근 → 과거 순으로 모든 trace 반환 */
    public List<QueryTrace> all() {
        return new ArrayList<>(traces);
    }

    public Optional<QueryTrace> byId(String id) {
        return traces.stream().filter(t -> t.id().equals(id)).findFirst();
    }

    public void clear() {
        traces.clear();
    }

    public int size() { return traces.size(); }
}
