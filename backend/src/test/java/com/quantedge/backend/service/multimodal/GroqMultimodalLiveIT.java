package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.agent.AgentRunContext;
import com.quantedge.backend.service.agent.specialist.ChartReading;
import com.quantedge.backend.service.agent.specialist.ChartVisionAgent;
import com.quantedge.backend.service.agent.specialist.SpecialistRunner;
import com.quantedge.backend.service.agent.specialist.Verification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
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

    private static SpecialistRunner liveRunner() {
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .options(OpenAiChatOptions.builder()
                        .apiKey(System.getenv("GROQ_API_KEY"))
                        .baseUrl(GROQ_BASE_URL)
                        .model("openai/gpt-oss-120b")
                        .build())
                .build();
        return new SpecialistRunner(chatModel, 2048);
    }

    private static AgentRunContext liveContext() {
        return AgentRunContext.standalone(User.builder().build(), java.util.List.of(), 6);
    }

    @Test
    void visionModelReadsAnImageSentAsSpringAiMediaIntoATypedResult() {
        ChartReading reading = liveRunner()
                .runStructured(
                        liveContext(),
                        liveProperties().getVisionModel(),
                        ChartVisionAgent.SYSTEM_PROMPT,
                        "Question: Which way is the line going?",
                        java.util.List.of(TestMedia.image("png", 400, 200)),
                        ChartReading.class);

        // TestMedia draws one red line rising from bottom-left to top-right.
        assertThat(reading.trend()).isEqualToIgnoringCase("UP");
    }

    @Test
    void textModelReturnsAParsableVerification() {
        Verification verification = liveRunner()
                .runStructured(
                        liveContext(),
                        "openai/gpt-oss-120b",
                        "Check each claim against: 30-session low 171.20, high 199.80. Within 2% is CONFIRMED.",
                        "Claims:" + System.lineSeparator() + "Support at 180" + System.lineSeparator()
                                + "30-day high near 200",
                        java.util.List.of(),
                        Verification.class);

        assertThat(verification.claims()).hasSize(2);
        assertThat(verification.claims().get(1).status()).isEqualTo(Verification.Status.CONFIRMED);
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
