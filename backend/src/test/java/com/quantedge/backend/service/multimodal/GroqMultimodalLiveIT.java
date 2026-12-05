package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import com.quantedge.backend.config.MultimodalProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Calls the real Groq API through the same Spring AI clients the app uses, to prove the wiring
 * (base URL, model ids, request shape) works end to end. Opt-in only: it never runs in the normal
 * build. Run with {@code GROQ_LIVE_TEST=true GROQ_API_KEY=... ./mvnw test -Dtest=GroqMultimodalLiveIT}.
 */
@EnabledIfEnvironmentVariable(named = "GROQ_LIVE_TEST", matches = "true")
class GroqMultimodalLiveIT {

    private static final String GROQ_BASE_URL = "https://api.groq.com/openai/v1";

    private static MultimodalProperties liveProperties() {
        MultimodalProperties properties = new MultimodalProperties();
        properties.setVisionModel(System.getenv().getOrDefault("GROQ_VISION_MODEL", "qwen/qwen3.8-27b"));
        properties.setSttModel(System.getenv().getOrDefault("GROQ_STT_MODEL", "whisper-large-v3-turbo"));
        return properties;
    }

    @Test
    void transcriptionReachesGroqThroughSpringAi() {
        VoiceTranscriptionService service =
                new VoiceTranscriptionService(liveProperties(), System.getenv("GROQ_API_KEY"), GROQ_BASE_URL);

        String text = service.transcribe(new MockMultipartFile("file", "tone.wav", "audio/wav", toneWav()));

        // A pure tone has no words; the point is that Groq accepted the request and answered.
        assertThat(text).isNotNull();
    }

    /** One second of a 440 Hz tone as 16 kHz mono 16-bit PCM WAV. */
    static byte[] toneWav() {
        int rate = 16_000;
        ByteBuffer pcm = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < rate; i++) {
            pcm.putShort((short) (3000 * Math.sin(2 * Math.PI * 440 * i / rate)));
        }
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes()).putInt(36 + pcm.capacity()).put("WAVE".getBytes());
        header.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1);
        header.putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        header.put("data".getBytes()).putInt(pcm.capacity());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(header.array());
        out.writeBytes(pcm.array());
        return out.toByteArray();
    }
}
