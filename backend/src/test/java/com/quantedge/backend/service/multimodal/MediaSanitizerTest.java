package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.imageio.ImageIO;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.service.multimodal.MediaSanitizer.DetectedType;
import com.quantedge.backend.service.multimodal.MediaSanitizer.PdfText;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MediaSanitizerTest {

    private MultimodalProperties properties;
    private MediaSanitizer sanitizer;

    @BeforeEach
    void setUp() {
        properties = new MultimodalProperties();
        sanitizer = new MediaSanitizer(properties);
    }

    @Test
    void detectsTypeFromMagicBytesNotFromAnyDeclaredType() {
        assertThat(MediaSanitizer.detect(TestMedia.image("png", 4, 4))).isEqualTo(DetectedType.PNG);
        assertThat(MediaSanitizer.detect(TestMedia.image("jpg", 4, 4))).isEqualTo(DetectedType.JPEG);
        assertThat(MediaSanitizer.detect(TestMedia.pdf("hello"))).isEqualTo(DetectedType.PDF);
        assertThat(MediaSanitizer.detect("<html><script>".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(DetectedType.UNKNOWN);
        assertThat(MediaSanitizer.detect(new byte[] {1, 2})).isEqualTo(DetectedType.UNKNOWN);
    }

    @Test
    void normalizeImageDownscalesLongestEdgeAndReencodesAsPng() throws IOException {
        byte[] out = sanitizer.normalizeImage(TestMedia.image("jpg", 3000, 1000));

        assertThat(MediaSanitizer.detect(out)).isEqualTo(DetectedType.PNG);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(img.getWidth()).isEqualTo(properties.getImageMaxEdgePx());
        assertThat(img.getHeight()).isEqualTo(523);
    }

    @Test
    void normalizeImageKeepsSmallImagesAtTheirSize() throws IOException {
        BufferedImage img =
                ImageIO.read(new ByteArrayInputStream(sanitizer.normalizeImage(TestMedia.image("png", 200, 100))));

        assertThat(img.getWidth()).isEqualTo(200);
        assertThat(img.getHeight()).isEqualTo(100);
    }

    @Test
    void normalizeImageStripsExifMetadata() {
        byte[] withExif = TestMedia.jpegWithExif("GPS-SECRET-LOCATION");
        assertThat(new String(withExif, StandardCharsets.ISO_8859_1)).contains("GPS-SECRET-LOCATION");

        byte[] out = sanitizer.normalizeImage(withExif);

        assertThat(new String(out, StandardCharsets.ISO_8859_1)).doesNotContain("GPS-SECRET-LOCATION");
    }

    @Test
    void rejectsImagesWhoseHeaderClaimsTooManyPixels() {
        assertThatThrownBy(() -> sanitizer.normalizeImage(TestMedia.pngHeaderOnly(20_000, 20_000)))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("too large");
    }

    @Test
    void rejectsBytesThatAreNotAnImage() {
        assertThatThrownBy(() -> sanitizer.normalizeImage(TestMedia.pdf("x")))
                .isInstanceOf(InvalidAttachmentException.class);
    }

    @Test
    void extractsPerPageTextAndFlagsPagesWithoutATextLayer() {
        PdfText pdf = sanitizer.extractPdfText(TestMedia.pdf("Revenue grew 12 percent to 94.9 billion", null));

        assertThat(pdf.pageCount()).isEqualTo(2);
        assertThat(pdf.text())
                .contains("[page 1]")
                .contains("Revenue grew 12 percent")
                .contains("[page 2]");
        assertThat(pdf.pagesWithoutText()).containsExactly(2);
    }

    @Test
    void rejectsPdfsOverThePageLimit() {
        properties.setMaxPdfPages(2);

        assertThatThrownBy(() -> sanitizer.extractPdfText(TestMedia.pdf("a", "b", "c")))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("limit is 2");
    }

    @Test
    void rejectsCorruptPdfs() {
        byte[] bytes = "%PDF-1.7 this is not really a pdf".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> sanitizer.extractPdfText(bytes)).isInstanceOf(InvalidAttachmentException.class);
    }

    @Test
    void rendersRequestedPagesToPng() {
        List<byte[]> pages = sanitizer.renderPages(TestMedia.pdf("one", null), List.of(2, 99));

        assertThat(pages).hasSize(1);
        assertThat(MediaSanitizer.detect(pages.get(0))).isEqualTo(DetectedType.PNG);
    }
}
