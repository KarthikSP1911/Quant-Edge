package com.quantedge.backend.service;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * HMAC-SHA256 signing for outbound webhooks to n8n, matching the Razorpay webhook's trust model
 * ({@link com.quantedge.backend.controller.RazorpayWebhookController}) but for a payload QuantEdge
 * itself produces. Signs {@code timestamp + "." + body} (not the body alone) so a replayed,
 * unmodified payload is still rejectable by an n8n-side timestamp-staleness check - n8n's Webhook
 * node has no built-in HMAC verification, so the receiving workflow must recompute this same
 * signature over the raw request body in a Code node (see docs/n8n-setup.md).
 */
@Component
public class WebhookSigner {

    private static final String ALGORITHM = "HmacSHA256";

    public String sign(String timestamp, String body, String secret) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] signature = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(signature);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute webhook signature", ex);
        }
    }
}
