package com.quantedge.backend.service.multimodal;

import java.io.IOException;

import com.openai.models.audio.AudioResponseFormat;
import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.exception.MultimodalUnavailableException;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Speech to text for voice questions. This is an input adapter, not an agent: it turns a short
 * recording into the text of a chat message or research objective, and the audio is never stored.
 * Uses Groq's OpenAI-compatible transcription endpoint (verified live, see
 * docs/integration-decisions.md Part C).
 */
@Service
public class VoiceTranscriptionService {

    /** A prompt hint so tickers and finance terms are transcribed in the form the agents expect. */
    private static final String VOCABULARY_HINT =
            "Stock research question. Tickers like AAPL, NVDA, TSLA, MSFT. Terms: EPS, RSI, moving average,"
                    + " support, resistance, earnings, guidance, 10-Q.";

    private final MultimodalProperties properties;
    private final TranscriptionModel transcriptionModel;

    @Autowired
    public VoiceTranscriptionService(
            MultimodalProperties properties,
            @Value("${spring.ai.openai.api-key}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.groq.com/openai/v1}") String baseUrl) {
        this(
                properties,
                OpenAiAudioTranscriptionModel.builder()
                        .options(OpenAiAudioTranscriptionOptions.builder()
                                .apiKey(apiKey)
                                .baseUrl(baseUrl)
                                .model(properties.getSttModel())
                                .responseFormat(AudioResponseFormat.JSON)
                                .language("en")
                                .prompt(VOCABULARY_HINT)
                                .build())
                        .build());
    }

    VoiceTranscriptionService(MultimodalProperties properties, TranscriptionModel transcriptionModel) {
        this.properties = properties;
        this.transcriptionModel = transcriptionModel;
    }

    public String transcribe(MultipartFile file) {
        if (!properties.isEnabled()) {
            throw new MultimodalUnavailableException();
        }
        if (file == null || file.isEmpty()) {
            throw new InvalidAttachmentException("No audio was uploaded.");
        }
        if (file.getSize() > properties.getMaxAudioBytes()) {
            throw new InvalidAttachmentException(
                    "Audio is larger than " + properties.getMaxAudioBytes() / (1024 * 1024) + " MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new InvalidAttachmentException("The audio could not be read.");
        }
        String extension = audioExtension(bytes);
        if (extension == null) {
            throw new InvalidAttachmentException("Audio must be WebM, Ogg, MP4/M4A, MP3 or WAV.");
        }
        ByteArrayResource audio = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                // Groq picks the decoder from the file extension.
                return "voice." + extension;
            }
        };
        String text = transcriptionModel
                .call(new AudioTranscriptionPrompt(audio))
                .getResult()
                .getOutput();
        return text == null ? "" : text.strip();
    }

    /** The container format from magic bytes, or null if it isn't one Groq accepts. */
    static String audioExtension(byte[] b) {
        if (b == null || b.length < 12) {
            return null;
        }
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
            return "webm";
        }
        if (b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S') {
            return "ogg";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'A' && b[10] == 'V') {
            return "wav";
        }
        if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            return "m4a";
        }
        if ((b[0] == 'I' && b[1] == 'D' && b[2] == '3') || ((b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0)) {
            return "mp3";
        }
        return null;
    }
}
