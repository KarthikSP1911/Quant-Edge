package com.quantedge.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.service.agent.specialist.ChartReading;
import com.quantedge.backend.service.agent.specialist.ChartVisionAgent;
import com.quantedge.backend.service.agent.specialist.DocumentAnalystAgent;
import com.quantedge.backend.service.agent.specialist.FilingDigest;
import com.quantedge.backend.service.agent.specialist.PortfolioExtractorAgent;
import com.quantedge.backend.service.multimodal.AttachmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The chat assistant's handoff to the perception specialists: it routes by attachment kind, only
 * for the signed-in user's own files, and labels the result as a perception to be checked.
 */
class ChatToolsAnalyzeAttachmentTest {

    private AttachmentService attachmentService;
    private ChartVisionAgent chartVisionAgent;
    private DocumentAnalystAgent documentAnalystAgent;
    private PortfolioExtractorAgent portfolioExtractorAgent;
    private ChatTools chatTools;
    private User user;

    @BeforeEach
    void setUp() {
        attachmentService = mock(AttachmentService.class);
        chartVisionAgent = mock(ChartVisionAgent.class);
        documentAnalystAgent = mock(DocumentAnalystAgent.class);
        portfolioExtractorAgent = mock(PortfolioExtractorAgent.class);
        chatTools = new ChatTools(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                attachmentService,
                chartVisionAgent,
                documentAnalystAgent,
                portfolioExtractorAgent,
                new MultimodalProperties());
        user = User.builder().id(UUID.randomUUID()).build();
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private Attachment owned(AttachmentKind kind) {
        Attachment attachment = Attachment.builder()
                .id(UUID.randomUUID())
                .user(user)
                .kind(kind)
                .mimeType("image/png")
                .originalFilename("file")
                .sha256("x")
                .build();
        when(attachmentService.requireOwned(user, List.of(attachment.getId()))).thenReturn(List.of(attachment));
        return attachment;
    }

    @Test
    void chartImagesGoToChartVisionAndComeBackLabelledAsPerception() {
        Attachment chart = owned(AttachmentKind.CHART_IMAGE);
        ChartReading reading = mock(ChartReading.class);
        when(chartVisionAgent.analyze(any(), eq(chart), eq("Where is support?")))
                .thenReturn(reading);

        Object result = chatTools.analyzeAttachment(chart.getId().toString(), "Where is support?");

        assertThat(result).isInstanceOf(ChatTools.AttachmentAnalysis.class);
        ChatTools.AttachmentAnalysis analysis = (ChatTools.AttachmentAnalysis) result;
        assertThat(analysis.specialist()).isEqualTo(ChartVisionAgent.NAME);
        assertThat(analysis.result()).isSameAs(reading);
        assertThat(analysis.note()).contains("getQuote");
        verifyNoInteractions(documentAnalystAgent, portfolioExtractorAgent);
    }

    @Test
    void documentsGoToTheDocumentAnalystWithADefaultQuestion() {
        Attachment pdf = owned(AttachmentKind.DOCUMENT);
        FilingDigest digest = mock(FilingDigest.class);
        when(documentAnalystAgent.analyze(any(), eq(pdf), anyString())).thenReturn(digest);

        Object result = chatTools.analyzeAttachment(pdf.getId().toString(), null);

        assertThat(((ChatTools.AttachmentAnalysis) result).specialist()).isEqualTo(DocumentAnalystAgent.NAME);
        verify(documentAnalystAgent).analyze(any(), eq(pdf), eq("Summarize what this file shows."));
        verifyNoInteractions(chartVisionAgent);
    }

    @Test
    void anotherUsersAttachmentIsRefusedWithoutCallingASpecialist() {
        UUID foreign = UUID.randomUUID();
        when(attachmentService.requireOwned(user, List.of(foreign)))
                .thenThrow(new InvalidAttachmentException("Attachment not found."));

        Object result = chatTools.analyzeAttachment(foreign.toString(), "What is this?");

        assertThat(result).asString().startsWith("Error executing analyzeAttachment");
        verifyNoInteractions(chartVisionAgent, documentAnalystAgent, portfolioExtractorAgent);
    }

    @Test
    void aMadeUpIdIsRefused() {
        Object result = chatTools.analyzeAttachment("chart-1", "What is this?");

        assertThat(result).asString().contains("not an attachment id");
        verifyNoInteractions(attachmentService, chartVisionAgent);
    }
}
