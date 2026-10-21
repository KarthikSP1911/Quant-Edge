package com.quantedge.backend.graph;

import java.util.List;
import java.util.Optional;

import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.ResearchNote;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.repository.ResearchNoteRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Rebuilds the graph from Postgres in batches - the recovery path for "Neo4j is a derived
 * projection that can be dropped and rebuilt." Only {@code Company}/{@code Sector}/
 * {@code ResearchNote} nodes are backfilled: {@code NewsArticle} nodes have no permanent Postgres
 * table to rebuild from (news lives in Qdrant, populated incrementally by
 * {@link com.quantedge.backend.rag.ingest.NewsIngestionService}'s own sync hook) - see
 * docs/integration-decisions.md.
 */
@Slf4j
@Service
public class GraphBackfillService {

    private static final int BATCH_SIZE = 200;

    private final CompanyRepository companyRepository;
    private final ResearchNoteRepository researchNoteRepository;
    private final Optional<GraphSyncService> graphSyncService;

    public GraphBackfillService(
            CompanyRepository companyRepository,
            ResearchNoteRepository researchNoteRepository,
            Optional<GraphSyncService> graphSyncService) {
        this.companyRepository = companyRepository;
        this.researchNoteRepository = researchNoteRepository;
        this.graphSyncService = graphSyncService;
    }

    public record BackfillResult(int companiesSynced, int researchNotesSynced) {}

    public BackfillResult rebuildAll() {
        GraphSyncService graphSync = graphSyncService.orElseThrow(
                () -> new IllegalStateException("Neo4j is not enabled (NEO4J_ENABLED=false)"));

        int companiesSynced = backfillCompanies(graphSync);
        int notesSynced = backfillResearchNotes(graphSync);
        log.info("Graph backfill complete: {} companies, {} research notes", companiesSynced, notesSynced);
        return new BackfillResult(companiesSynced, notesSynced);
    }

    private int backfillCompanies(GraphSyncService graphSync) {
        List<Company> companies = companyRepository.findAll();
        companies.forEach(graphSync::upsertCompanyWithSector);
        return companies.size();
    }

    private int backfillResearchNotes(GraphSyncService graphSync) {
        int synced = 0;
        int page = 0;
        Page<ResearchNote> batch;
        do {
            batch = researchNoteRepository.findAll(PageRequest.of(page, BATCH_SIZE));
            batch.forEach(graphSync::upsertResearchNote);
            synced += batch.getNumberOfElements();
            page++;
        } while (batch.hasNext());
        return synced;
    }
}
