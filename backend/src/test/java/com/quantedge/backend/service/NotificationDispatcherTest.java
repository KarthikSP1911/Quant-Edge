package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;

import com.quantedge.backend.entity.NotificationOutbox;
import com.quantedge.backend.enums.NotificationOutboxStatus;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@ExtendWith(MockitoExtension.class)
class NotificationDispatcherTest {

    @Mock
    private RestClient restClient;

    @Mock
    private RestClient.RequestBodyUriSpec requestBodyUriSpec;

    @Mock
    private RestClient.RequestBodySpec requestBodySpec;

    @Mock
    private RestClient.ResponseSpec responseSpec;

    @Mock
    private NotificationOutboxRepository notificationOutboxRepository;

    private WebhookSigner webhookSigner;

    @BeforeEach
    void setUp() {
        webhookSigner = new WebhookSigner();
    }

    /** Stubs the post().uri().header().header().contentType().body().retrieve() chain used by {@code attempt}. */
    private void stubRestClientChain() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri(anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(any())).thenReturn(requestBodySpec);
        when(requestBodySpec.body(anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
    }

    private NotificationOutbox outbox() {
        return NotificationOutbox.builder().payloadJson("{\"symbol\":\"AAPL\"}").build();
    }

    @Test
    void disabledDispatcherNeverQueriesOutbox() {
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, false, "http://n8n/webhook", "secret", 6, 30);

        dispatcher.dispatchPending();

        verifyNoInteractions(notificationOutboxRepository, restClient);
    }

    @Test
    void enabledButUnconfiguredNeverQueriesOutbox() {
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, true, "", "", 6, 30);

        dispatcher.dispatchPending();

        verifyNoInteractions(notificationOutboxRepository, restClient);
    }

    @Test
    void successfulDeliveryMarksSent() {
        stubRestClientChain();
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, true, "http://n8n/webhook", "secret", 6, 30);
        NotificationOutbox outbox = outbox();

        dispatcher.attempt(outbox);

        assertThat(outbox.getStatus()).isEqualTo(NotificationOutboxStatus.SENT);
        assertThat(outbox.getAttemptCount()).isEqualTo(1);
        verify(notificationOutboxRepository).save(outbox);
    }

    @Test
    void unreachableN8nSchedulesRetryWithBackoff() {
        stubRestClientChain();
        when(requestBodySpec.retrieve()).thenThrow(new RestClientException("connection refused"));
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, true, "http://n8n/webhook", "secret", 6, 30);
        NotificationOutbox outbox = outbox();

        dispatcher.attempt(outbox);

        assertThat(outbox.getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
        assertThat(outbox.getAttemptCount()).isEqualTo(1);
        assertThat(outbox.getNextAttemptAt()).isAfter(Instant.now());
    }

    @Test
    void exhaustingMaxAttemptsMarksDead() {
        stubRestClientChain();
        when(requestBodySpec.retrieve()).thenThrow(new RestClientException("connection refused"));
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, true, "http://n8n/webhook", "secret", 2, 1);
        NotificationOutbox outbox = outbox();
        outbox.setAttemptCount(1); // one failure already recorded

        dispatcher.attempt(outbox);

        assertThat(outbox.getStatus()).isEqualTo(NotificationOutboxStatus.DEAD);
        assertThat(outbox.getAttemptCount()).isEqualTo(2);
    }

    @Test
    void priceSyncIsUnaffectedWhenDisabled_doesNotThrow() {
        NotificationDispatcher dispatcher = new NotificationDispatcher(
                notificationOutboxRepository, restClient, webhookSigner, false, "", "", 6, 30);

        assertThatCode(dispatcher::dispatchPending).doesNotThrowAnyException();
    }
}
