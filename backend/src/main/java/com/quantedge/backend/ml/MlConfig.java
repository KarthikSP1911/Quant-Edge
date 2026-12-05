package com.quantedge.backend.ml;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires the ML risk forecaster, entirely behind {@code ml.enabled} (env {@code ML_ENABLED}, default
 * off). Like the Neo4j integration, every ML bean is individually conditional, so with the flag
 * off no request to the ML service is ever made. The read side ({@code RiskQueryService}) is always
 * present and simply finds no forecasts.
 */
@Configuration
public class MlConfig {

    @Bean
    @ConditionalOnProperty(name = "ml.enabled", havingValue = "true")
    public RestClient mlRestClient(
            @Value("${ml.service-url}") String baseUrl, @Value("${ml.timeout-ms:20000}") long timeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
