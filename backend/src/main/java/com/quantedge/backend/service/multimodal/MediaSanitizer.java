package com.quantedge.backend.service.multimodal;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.exception.InvalidAttachmentException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * Turns untrusted uploaded bytes into something safe to store and send to a model. The file type is
 * decided from its magic bytes, never from the client's declared content type. Images are decoded
 * and re-encoded as PNG, which drops EXIF and any trailing payload, and are downscaled. PDFs are
 * parsed with PDFBox (which never runs embedded JavaScript) for per-page text, and pages without a
 * text layer can be rendered to PNG for the vision model.
 */
@Component
public class MediaSanitizer {

    /** Reject images whose header claims more pixels than this before decoding them (decompression bombs). */
    static final long MAX_DECODED_PIXELS = 40_000_000L;

    private static final int SCANNED_PAGE_DPI = 110;
    private static final int MIN_TEXT_CHARS_PER_PAGE = 20;

    public enum DetectedType {
        PNG("image/png"),
        JPEG("image/jpeg"),
        PDF("application/pdf"),
        UNKNOWN("application/octet-stream");

        private final String mimeType;

        DetectedType(String mimeType) {
            this.mimeType = mimeType;
        }

        public String mimeType() {
            return mimeType;
        }

        public boolean isImage() {
            return this == PNG || this == JPEG;
        }
    }

    /** One PDF's extracted text, already tagged with page markers, and its page count. */
    public record PdfText(String text, int pageCount, List<Integer> pagesWithoutText) {}

    private final MultimodalProperties properties;

    public MediaSanitizer(MultimodalProperties properties) {
        this.properties = properties;
    }

    public static DetectedType detect(byte[] bytes) {
        if (bytes == null || bytes.length < 8) {
            return DetectedType.UNKNOWN;
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return DetectedType.PNG;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return DetectedType.JPEG;
        }
        if (bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-') {
            return DetectedType.PDF;
        }
        return DetectedType.UNKNOWN;
    }

    /** Decodes, flattens onto white, downscales to the configured longest edge and re-encodes as PNG. */
    public byte[] normalizeImage(byte[] bytes) {
        BufferedImage source = decodeBounded(bytes);
        int maxEdge = properties.getImageMaxEdgePx();
        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) maxEdge / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));

        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, targetWidth, targetHeight);
            g.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            g.dispose();
        }
        return toPng(target);
    }

    public PdfText extractPdfText(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new InvalidAttachmentException("Encrypted or password-protected PDFs are not supported.");
            }
            int pages = document.getNumberOfPages();
            if (pages == 0) {
                throw new InvalidAttachmentException("The PDF has no pages.");
            }
            if (pages > properties.getMaxPdfPages()) {
                throw new InvalidAttachmentException(
                        "PDF has " + pages + " pages; the limit is " + properties.getMaxPdfPages() + ".");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            StringBuilder text = new StringBuilder();
            List<Integer> blankPages = new ArrayList<>();
            for (int page = 1; page <= pages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(document).strip();
                if (pageText.length() < MIN_TEXT_CHARS_PER_PAGE) {
                    blankPages.add(page);
                }
                text.append("[page ")
                        .append(page)
                        .append("]\n")
                        .append(pageText)
                        .append("\n\n");
            }
            return new PdfText(text.toString().strip(), pages, blankPages);
        } catch (IOException e) {
            throw new InvalidAttachmentException("The file is not a readable PDF.");
        }
    }

    /** Renders the given 1-based pages to PNG (downscaled like any image), for the vision fallback. */
    public List<byte[]> renderPages(byte[] pdfBytes, List<Integer> pages) {
        List<byte[]> images = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int page : pages) {
                if (page < 1 || page > document.getNumberOfPages()) {
                    continue;
                }
                BufferedImage rendered = renderer.renderImageWithDPI(page - 1, SCANNED_PAGE_DPI, ImageType.RGB);
                images.add(normalizeImage(toPng(rendered)));
            }
        } catch (IOException e) {
            throw new InvalidAttachmentException("The file is not a readable PDF.");
        }
        return images;
    }

    private BufferedImage decodeBounded(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new InvalidAttachmentException("The image could not be decoded.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_DECODED_PIXELS) {
                    throw new InvalidAttachmentException("The image dimensions are too large.");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw new InvalidAttachmentException("The image could not be decoded.");
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new InvalidAttachmentException("The image could not be decoded.");
        }
    }

    private static byte[] toPng(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("PNG encoding failed", e);
        }
    }
}
