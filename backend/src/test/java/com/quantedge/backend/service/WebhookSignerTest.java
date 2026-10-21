package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WebhookSignerTest {

    private final WebhookSigner signer = new WebhookSigner();

    @Test
    void sameInputsProduceSameSignature() {
        String sig1 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret");
        String sig2 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret");

        assertThat(sig1).isEqualTo(sig2);
        assertThat(sig1).hasSize(64); // hex-encoded SHA-256
    }

    @Test
    void differentTimestampProducesDifferentSignature() {
        String sig1 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret");
        String sig2 = signer.sign("1700000000001", "{\"alertId\":\"abc\"}", "secret");

        assertThat(sig1).isNotEqualTo(sig2);
    }

    @Test
    void differentSecretProducesDifferentSignature() {
        String sig1 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret-a");
        String sig2 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret-b");

        assertThat(sig1).isNotEqualTo(sig2);
    }

    @Test
    void differentBodyProducesDifferentSignature() {
        String sig1 = signer.sign("1700000000000", "{\"alertId\":\"abc\"}", "secret");
        String sig2 = signer.sign("1700000000000", "{\"alertId\":\"xyz\"}", "secret");

        assertThat(sig1).isNotEqualTo(sig2);
    }
}
