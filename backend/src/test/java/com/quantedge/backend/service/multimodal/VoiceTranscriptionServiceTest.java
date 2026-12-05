package com.quantedge.backend.service.multimodal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.exception.MultimodalUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.audio.transcription.AudioTranscription;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.AudioTranscriptionResponse;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class VoiceTranscriptionServiceTest {

    private static final byte[] WEBM = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final byte[] WAV = "RIFF\0\0\0\0WAVEfmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final byte[] M4A = {0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'M', '4', 'A', ' '};

    @Mock
    private TranscriptionModel transcriptionModel;

    private MultimodalProperties properties;
    private VoiceTranscriptionService service;

    @BeforeEach
    void setUp() {
        properties = new MultimodalProperties();
        service = new VoiceTranscriptionService(properties, transcriptionModel);
    }

    @Test
    void detectsBrowserRecorderFormatsFromMagicBytes() {
        assertThat(VoiceTranscriptionService.audioExtension(WEBM)).isEqualTo("webm");
        assertThat(VoiceTranscriptionService.audioExtension(WAV)).isEqualTo("wav");
        assertThat(VoiceTranscriptionService.audioExtension(M4A)).isEqualTo("m4a");
        assertThat(VoiceTranscriptionService.audioExtension("OggS\0\0\0\0\0\0\0\0".getBytes()))
                .isEqualTo("ogg");
        assertThat(VoiceTranscriptionService.audioExtension("ID3\0\0\0\0\0\0\0\0\0".getBytes()))
                .isEqualTo("mp3");
        assertThat(VoiceTranscriptionService.audioExtension("%PDF-1.7 hello".getBytes()))
                .isNull();
    }

    @Test
    void transcribesAndNamesTheFileByDetectedFormat() {
        when(transcriptionModel.call(any(AudioTranscriptionPrompt.class)))
                .thenReturn(new AudioTranscriptionResponse(new AudioTranscription("  Is NVDA overbought?  ")));

        String text = service.transcribe(new MockMultipartFile("file", "blob", "audio/webm", WEBM));

        assertThat(text).isEqualTo("Is NVDA overbought?");
        ArgumentCaptor<AudioTranscriptionPrompt> prompt = ArgumentCaptor.forClass(AudioTranscriptionPrompt.class);
        verify(transcriptionModel).call(prompt.capture());
        assertThat(prompt.getValue().getInstructions().getFilename()).isEqualTo("voice.webm");
    }

    @Test
    void rejectsNonAudioWithoutCallingTheModel() {
        assertThatThrownBy(() -> service.transcribe(
                        new MockMultipartFile("file", "x.webm", "audio/webm", "%PDF-1.7 not audio".getBytes())))
                .isInstanceOf(InvalidAttachmentException.class);
        verify(transcriptionModel, never()).call(any(AudioTranscriptionPrompt.class));
    }

    @Test
    void rejectsOversizeAudio() {
        properties.setMaxAudioBytes(4);

        assertThatThrownBy(() -> service.transcribe(new MockMultipartFile("file", "v.webm", "audio/webm", WEBM)))
                .isInstanceOf(InvalidAttachmentException.class)
                .hasMessageContaining("larger than");
    }

    @Test
    void refusesWhenMultimodalIsDisabled() {
        properties.setEnabled(false);

        assertThatThrownBy(() -> service.transcribe(new MockMultipartFile("file", "v.webm", "audio/webm", WEBM)))
                .isInstanceOf(MultimodalUnavailableException.class);
    }
}
