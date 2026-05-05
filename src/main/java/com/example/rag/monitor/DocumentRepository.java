package com.example.rag.monitor;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public interface DocumentRepository extends JpaRepository<VectorStoreEntity, UUID> {

    @Query(value = """
            SELECT metadata->>'source'                    AS source,
                   CAST(COUNT(*) AS int)                  AS chunks,
                   COALESCE(MIN((metadata->>'ingestedAt')::bigint), 0) AS firstIngestedAt
            FROM vector_store
            WHERE metadata->>'source' IS NOT NULL
            GROUP BY metadata->>'source'
            ORDER BY firstIngestedAt DESC NULLS LAST
            """, nativeQuery = true)
    List<DocumentSummaryProjection> findDocumentSummaries();

    @Query(value = """
            SELECT CAST(COUNT(DISTINCT metadata->>'source') AS bigint) AS documents,
                   CAST(COUNT(*) AS bigint)                            AS chunks
            FROM vector_store
            """, nativeQuery = true)
    StatsProjection findStats();

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM vector_store WHERE metadata->>'source' = :source", nativeQuery = true)
    int deleteBySource(@Param("source") String source);

    // --- Projection interfaces ---

    interface DocumentSummaryProjection {
        String getSource();
        int getChunks();
        long getFirstIngestedAt();
    }

    interface StatsProjection {
        long getDocuments();
        long getChunks();
    }

    // --- DTO for backward compatibility ---

    record DocumentSummary(String source, int chunks, long firstIngestedAt) {}

    default List<DocumentSummary> listDocuments() {
        return findDocumentSummaries().stream()
                .map(p -> new DocumentSummary(p.getSource(), p.getChunks(), p.getFirstIngestedAt()))
                .toList();
    }

    default Map<String, Number> stats() {
        StatsProjection s = findStats();
        return Map.of("documents", s.getDocuments(), "chunks", s.getChunks());
    }
}
