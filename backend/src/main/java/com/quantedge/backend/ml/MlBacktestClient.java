package com.quantedge.backend.ml;

import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.exception.InvalidBacktestRequestException;
import com.quantedge.backend.ml.MlContracts.BacktestRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Runs strategy backtests in the ML service. Same {@code X-ML-Key} auth as {@link MlRiskClient}. */
@Component
@ConditionalOnProperty(name = "ml.enabled", havingValue = "true")
public class MlBacktestClient {

    private final RestClient restClient;
    private final String sharedSecret;

    public MlBacktestClient(
            @Qualifier("mlRestClient") RestClient mlRestClient, @Value("${ml.shared-secret}") String sharedSecret) {
        this.restClient = mlRestClient;
        this.sharedSecret = sharedSecret;
    }

    /**
     * The ML service's result as raw JSON, stored as-is. A 422 (e.g. too little history in the
     * window) becomes a 400 for the caller; anything else is an upstream failure.
     */
    public String run(BacktestRequest request) {
        try {
            return restClient
                    .post()
                    .uri("/v1/backtest/run")
                    .header(MlRiskClient.KEY_HEADER, sharedSecret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().isSameCodeAs(HttpStatus.UNPROCESSABLE_ENTITY)) {
                throw new InvalidBacktestRequestException("The backtest could not run on this window of data");
            }
            throw new ExternalApiException("ML service backtest failed", ex);
        } catch (RestClientException ex) {
            throw new ExternalApiException("ML service backtest failed", ex);
        }
    }
}
