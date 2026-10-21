package com.quantedge.backend.rag.retrieval;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.quantedge.backend.graph.GraphQueryService;
import com.quantedge.backend.graph.GraphQueryService.RelatedCompany;
import com.quantedge.backend.rag.ingest.KnowledgeIngestionService;
import com.quantedge.backend.rag.ingest.SourceType;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

/**
 * Retrieval over a Qdrant collection: dense-only, or dense+sparse (BM25) fused with Reciprocal
 * Rank Fusion, optionally followed by an LLM rerank pass. The eval harness runs every combination
 * of these against the gold set; the production {@code queryKnowledgeBase} tool uses dense-only.
 */
@Service
public class KnowledgeBaseService {

    private static final int HYBRID_FETCH_MULTIPLIER = 4;

    // Overfetch before applying the recency boost so a fresher-but-slightly-less-similar news
    // chunk outside the raw top-K can still surface once boosted, then trim back to topK.
    private static final int RECENCY_FETCH_MULTIPLIER = 3;

    /** Max extra graph-related chunks {@link #denseSearchWithGraphExpansion} may add beyond topK. */
    private static final int GRAPH_EXPANSION_SLOTS = 3;

    private final LlmRerankService llmRerankService;

    public KnowledgeBaseService(LlmRerankService llmRerankService) {
        this.llmRerankService = llmRerankService;
    }

    public List<KnowledgeChunkResult> denseSearch(VectorStore vectorStore, String query, int topK) {
        List<Document> results = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK * RECENCY_FETCH_MULTIPLIER)
                .build());
        List<KnowledgeChunkResult> boosted =
                RecencyRanking.boost(results.stream().map(this::toResult).toList());
        return boosted.size() > topK ? boosted.subList(0, topK) : boosted;
    }

    /**
     * Additive to {@link #denseSearch}, never a replacement path: re-uses the same overfetched
     * candidate pool (one extra Qdrant call at most) and, if {@code primarySymbol} has graph
     * neighbors, lets up to {@value #GRAPH_EXPANSION_SLOTS} chunks about those related companies
     * back in even if they ranked below {@code topK} on relevance alone. Gated by
     * {@code quantedge.rag.graph-expansion.enabled} (default off) at the call site - see
     * docs/integration-decisions.md for why this has not been validated against the eval harness
     * with real Qdrant/Neo4j credentials, and must stay off until it has.
     */
    public List<KnowledgeChunkResult> denseSearchWithGraphExpansion(
            VectorStore vectorStore,
            GraphQueryService graphQueryService,
            String query,
            String primarySymbol,
            int topK) {
        List<KnowledgeChunkResult> primary = denseSearch(vectorStore, query, topK);
        if (primarySymbol == null || primarySymbol.isBlank()) {
            return primary;
        }

        Set<String> relatedSymbols = graphQueryService.relatedCompanies(primarySymbol, 1, 5).stream()
                .map(RelatedCompany::symbol)
                .collect(Collectors.toSet());
        if (relatedSymbols.isEmpty()) {
            return primary;
        }

        List<KnowledgeChunkResult> widerPool = denseSearch(vectorStore, query, topK * RECENCY_FETCH_MULTIPLIER);
        Set<String> alreadyIncluded =
                primary.stream().map(KnowledgeChunkResult::docId).collect(Collectors.toCollection(HashSet::new));
        List<KnowledgeChunkResult> expanded = new ArrayList<>(primary);
        for (KnowledgeChunkResult candidate : widerPool) {
            if (expanded.size() - primary.size() >= GRAPH_EXPANSION_SLOTS) {
                break;
            }
            if (alreadyIncluded.contains(candidate.docId())) {
                continue;
            }
            if (candidate.symbol() != null && relatedSymbols.contains(candidate.symbol())) {
                expanded.add(candidate);
                alreadyIncluded.add(candidate.docId());
            }
        }
        return expanded;
    }

    public List<KnowledgeChunkResult> hybridSearch(
            VectorStore vectorStore, Bm25Index bm25Index, String query, int topK) {
        int fetchK = topK * HYBRID_FETCH_MULTIPLIER;
        List<KnowledgeChunkResult> dense = denseSearch(vectorStore, query, fetchK);
        List<KnowledgeChunkResult> sparse = bm25Index.search(query, fetchK);
        return ReciprocalRankFusion.fuse(dense, sparse, topK);
    }

    public List<KnowledgeChunkResult> search(RetrievalRequest request) {
        List<KnowledgeChunkResult> candidates = request.hybrid()
                ? hybridSearch(
                        request.vectorStore(), request.bm25Index().orElseThrow(), request.query(), request.candidateK())
                : denseSearch(request.vectorStore(), request.query(), request.candidateK());
        if (!request.rerank()) {
            return candidates.size() > request.topK() ? candidates.subList(0, request.topK()) : candidates;
        }
        return llmRerankService.rerank(request.query(), candidates, request.topK());
    }

    private KnowledgeChunkResult toResult(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        return new KnowledgeChunkResult(
                (String) metadata.get(KnowledgeIngestionService.META_DOC_ID),
                SourceType.valueOf((String) metadata.get(KnowledgeIngestionService.META_SOURCE_TYPE)),
                (String) metadata.get(KnowledgeIngestionService.META_SYMBOL),
                (String) metadata.get(KnowledgeIngestionService.META_TITLE),
                document.getText(),
                document.getScore() == null ? 0.0 : document.getScore(),
                (String) metadata.get(KnowledgeIngestionService.META_SOURCE),
                (String) metadata.get(KnowledgeIngestionService.META_URL),
                KnowledgeIngestionService.readPublishedAt(metadata));
    }

    /**
     * @param candidateK how many candidates to fetch before an optional rerank narrows down to topK - a
     *     wider candidate pool for rerank to choose from than the final topK returned to the caller.
     */
    public record RetrievalRequest(
            VectorStore vectorStore,
            Optional<Bm25Index> bm25Index,
            String query,
            boolean hybrid,
            boolean rerank,
            int candidateK,
            int topK) {}
}
