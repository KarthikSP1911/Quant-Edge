package com.quantedge.backend.ml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.ml.MlContracts.PredictRequest;
import com.quantedge.backend.ml.MlContracts.PredictResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MlRiskClientTest {

    private MockRestServiceServer server;
    private MlRiskClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ml:8001");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MlRiskClient(builder.build(), "s3cret");
    }

    @Test
    void sendsTheSharedSecretAndParsesForecasts() {
        server.expect(requestTo("http://ml:8001/v1/volatility/predict"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-ML-Key", "s3cret"))
                .andRespond(withSuccess(
                        """
                        {"forecasts":[{"symbol":"AAPL","asOf":"2026-12-04","horizonDays":5,"predictedVol":0.16,
                          "recentVol":0.25,"typicalVol":0.21,"regime":"NORMAL","probLow":0.47,"probNormal":0.33,
                          "probHigh":0.2,"regimeLo":0.15,"regimeHi":0.26,
                          "drivers":[{"feature":"rv_66","label":"Past-quarter volatility","impact":-0.12}],
                          "modelVersion":"vol-lgbm-v1"}],"skipped":["META"]}
                        """,
                        MediaType.APPLICATION_JSON));

        PredictResponse response = client.predict(new PredictRequest(List.of(), List.of()));

        assertThat(response.skipped()).containsExactly("META");
        assertThat(response.forecasts()).singleElement().satisfies(f -> {
            assertThat(f.regime()).isEqualTo("NORMAL");
            assertThat(f.regimeHi()).isEqualTo(0.26);
            assertThat(f.drivers().get(0).label()).isEqualTo("Past-quarter volatility");
        });
        server.verify();
    }

    @Test
    void wrapsServiceFailures() {
        server.expect(requestTo("http://ml:8001/v1/model/card")).andRespond(withServerError());
        assertThatThrownBy(client::modelCardJson).isInstanceOf(ExternalApiException.class);
    }
}
