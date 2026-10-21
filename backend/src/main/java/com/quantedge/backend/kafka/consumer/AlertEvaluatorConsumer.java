package com.quantedge.backend.kafka.consumer;

import com.quantedge.backend.kafka.dto.PriceEventMessage;
import com.quantedge.backend.service.AlertEvaluationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * A second, independent consumer of {@code stock-prices} in its own consumer group - distinct
 * from {@code quantedge.consumer.group-id} (the order matcher's group) - so it receives every
 * price tick regardless of the matcher's consumption, and a failure here can never affect order
 * matching or trade execution. See {@link com.quantedge.backend.kafka.KafkaConsumerConfig} for
 * why the container factory itself is shared; the {@code groupId} override here is what gives
 * this listener its own, independent delivery.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlertEvaluatorConsumer {

    private final AlertEvaluationService alertEvaluationService;

    @KafkaListener(topics = "${app.kafka.topic.stock-prices}", groupId = "quantedge-alert-evaluator")
    public void onPriceEvent(PriceEventMessage message, Acknowledgment ack) {
        try {
            alertEvaluationService.evaluateSymbol(message.symbol(), message.price());
        } catch (Exception ex) {
            // A failure evaluating alerts for one symbol must never block the price stream or
            // retry indefinitely - log and move on, same resilience pattern as PriceSyncScheduler.
            log.warn("Alert evaluation failed for symbol={}", message.symbol(), ex);
        }
        ack.acknowledge();
    }
}
