package com.quantedge.backend.graph;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;

import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.ResearchNote;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.repository.ResearchNoteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class GraphBackfillServiceTest {

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private ResearchNoteRepository researchNoteRepository;

    @Mock
    private GraphSyncService graphSyncService;

    @Test
    void throwsWhenNeo4jDisabled() {
        GraphBackfillService service =
                new GraphBackfillService(companyRepository, researchNoteRepository, Optional.empty());

        assertThatThrownBy(service::rebuildAll).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(companyRepository, researchNoteRepository);
    }

    @Test
    void syncsEveryCompanyAndPagesThroughResearchNotes() {
        Company apple = Company.builder().symbol("AAPL").build();
        Company msft = Company.builder().symbol("MSFT").build();
        when(companyRepository.findAll()).thenReturn(List.of(apple, msft));

        ResearchNote note = ResearchNote.builder().build();
        Page<ResearchNote> firstPage = new PageImpl<>(List.of(note), PageRequest.of(0, 200), 1);
        when(researchNoteRepository.findAll(PageRequest.of(0, 200))).thenReturn(firstPage);

        GraphBackfillService service =
                new GraphBackfillService(companyRepository, researchNoteRepository, Optional.of(graphSyncService));

        GraphBackfillService.BackfillResult result = service.rebuildAll();

        assertThat(result.companiesSynced()).isEqualTo(2);
        assertThat(result.researchNotesSynced()).isEqualTo(1);
        verify(graphSyncService).upsertCompanyWithSector(apple);
        verify(graphSyncService).upsertCompanyWithSector(msft);
        verify(graphSyncService).upsertResearchNote(note);
    }
}
