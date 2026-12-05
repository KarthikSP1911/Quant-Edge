package com.quantedge.backend.ml;

import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.ml.MlContracts.PredictRequest;
import com.quantedge.backend.ml.MlContracts.PredictResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Calls the internal ML service. Authenticated with the shared {@code X-ML-Key} secret. */
@Component
@ConditionalOnProperty(name = "ml.enabled", havingValue = "true")
public class MlRiskClient {

    static final String KEY_HEADER = "X-ML-Key";

    private final RestClient restClient;
    private final String sharedSecret;

    public MlRiskClient(
            @Qualifier("mlRestClient") RestClient mlRestClient, @Value("${ml.shared-secret}") String sharedSecret) {
        this.restClient = mlRestClient;
        this.sharedSecret = sharedSecret;
    }

    public PredictResponse predict(PredictRequest request) {
        try {
            return restClient
                    .post()
                    .uri("/v1/volatility/predict")
                    .header(KEY_HEADER, sharedSecret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(PredictResponse.class);
        } catch (RestClientException ex) {
            throw new ExternalApiException("ML service prediction failed", ex);
        }
    }

    /** The model card (meta + offline evaluation metrics) as raw JSON. */
    public String modelCardJson() {
        try {
            return restClient
                    .get()
                    .uri("/v1/model/card")
                    .header(KEY_HEADER, sharedSecret)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException ex) {
            throw new ExternalApiException("ML service model card request failed", ex);
        }
    }
}
