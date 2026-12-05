package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.exception.MultimodalUnavailableException;
import com.quantedge.backend.repository.AttachmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

    @Mock
    private AttachmentRepository attachmentRepository;

    private MultimodalProperties properties;
    private AttachmentService service;
    private User user;

    @BeforeEach
    void setUp() {
        properties = new MultimodalProperties();
        properties.setVisionModel("qwen/qwen3.8-27b");
        service = new AttachmentService(attachmentRepository, new MediaSanitizer(properties), properties);
        user = User.builder().id(UUID.randomUUID()).build();
    }

    private void noExistingRow() {
        when(attachmentRepository.findByUserIdAndSha256(eq(user.getId()), any()))
                .thenReturn(Optional.empty());
    }

    @Test
    void storesChartImageAsNormalizedPng() {
        noExistingRow();
        when(attachmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Attachment saved = service.store(user, TestMedia.image("jpg", 40, 20), "chart.jpg", AttachmentKind.CHART_IMAGE);

        assertThat(saved.getMimeType()).isEqualTo("image/png");
        assertThat(MediaSanitizer.detect(saved.getContent())).isEqualTo(MediaSanitizer.DetectedType.PNG);
        assertThat(saved.getOriginalFilename()).isEqualTo("chart.jpg");
        assertThat(saved.getSha256()).hasSize(64);
    }

    @Test
    void storesPdfWithExtractedText() {
        noExistingRow();
        when(attachmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Attachment saved = service.store(user, TestMedia.pdf("EPS 1.64 diluted"), "10q.pdf", AttachmentKind.DOCUMENT);

        assertThat(saved.getPageCount()).isEqualTo(1);
        assertThat(saved.getExtractedText()).contains("EPS 1.64 diluted");
    }

    @Test
    void rejectsPdfUploadedAsAnImageAndImageUploadedAsDocument() {
        noExistingRow();

        assertThatThrownBy(() -> service.store(user, TestMedia.pdf("x"), "a.png", AttachmentKind.CHART_IMAGE))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("PNG or JPEG");
        assertThatThrownBy(() -> service.store(user, TestMedia.image("png", 4, 4), "a.pdf", AttachmentKind.DOCUMENT))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("PDF");
        verify(attachmentRepository, never()).save(any());
    }

    @Test
    void rejectsOversizeImages() {
        noExistingRow();
        properties.setMaxImageBytes(10);

        assertThatThrownBy(() -> service.store(
                        user, TestMedia.image("png", 40, 40), "big.png", AttachmentKind.PORTFOLIO_SCREENSHOT))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("larger than");
    }

    @Test
    void reuploadOfSameFileAndKindReturnsExistingRow() {
        Attachment existing =
                Attachment.builder().kind(AttachmentKind.CHART_IMAGE).build();
        when(attachmentRepository.findByUserIdAndSha256(eq(user.getId()), any()))
                .thenReturn(Optional.of(existing));

        Attachment result = service.store(user, TestMedia.image("png", 4, 4), "c.png", AttachmentKind.CHART_IMAGE);

        assertThat(result).isSameAs(existing);
        verify(attachmentRepository, never()).save(any());
    }

    @Test
    void refusesUploadsWhenNoVisionModelIsConfigured() {
        properties.setVisionModel(" ");

        assertThatThrownBy(() -> service.store(user, TestMedia.image("png", 4, 4), "c.png", AttachmentKind.CHART_IMAGE))
                .isInstanceOf(MultimodalUnavailableException.class);
    }

    @Test
    void requireOwnedThrowsWhenAnyIdIsNotTheUsers() {
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        when(attachmentRepository.findByIdInAndUserId(anyCollection(), eq(user.getId())))
                .thenReturn(List.of(Attachment.builder().id(mine).build()));

        assertThatThrownBy(() -> service.requireOwned(user, List.of(mine, theirs)))
                .isInstanceOf(InvalidAttachmentException.class);
    }

    @Test
    void requireOwnedCapsAttachmentsPerRequest() {
        properties.setMaxAttachmentsPerRun(1);

        assertThatThrownBy(() -> service.requireOwned(user, List.of(UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("At most 1");
    }
}
