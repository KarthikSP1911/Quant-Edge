package com.quantedge.backend.ml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import com.quantedge.backend.dto.request.StrategySpec;
import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.exception.InvalidBacktestRequestException;
import com.quantedge.backend.ml.MlContracts.BacktestRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MlBacktestClientTest {

    private MockRestServiceServer server;
    private MlBacktestClient client;

    private final BacktestRequest request =
            new BacktestRequest(new StrategySpec.SmaCross(20, 50), List.of(), List.of(), "2025-01-02", 10_000, 0, 5);

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ml:8001");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MlBacktestClient(builder.build(), "s3cret");
    }

    @Test
    void sendsTheTypedStrategyAndReturnsTheRawResult() {
        server.expect(requestTo("http://ml:8001/v1/backtest/run"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-ML-Key", "s3cret"))
                .andExpect(content()
                        .json("{\"strategy\":{\"type\":\"SMA_CROSS\",\"fast\":20,\"slow\":50},"
                                + "\"startDate\":\"2025-01-02\",\"slippageBps\":5.0}"))
                .andRespond(withSuccess("{\"metrics\":{}}", MediaType.APPLICATION_JSON));

        assertThat(client.run(request)).isEqualTo("{\"metrics\":{}}");
        server.verify();
    }

    @Test
    void unprocessableWindowBecomesABadRequest() {
        server.expect(requestTo("http://ml:8001/v1/backtest/run"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

        assertThatThrownBy(() -> client.run(request)).isInstanceOf(InvalidBacktestRequestException.class);
    }

    @Test
    void serverErrorsAreUpstreamFailures() {
        server.expect(requestTo("http://ml:8001/v1/backtest/run")).andRespond(withServerError());

        assertThatThrownBy(() -> client.run(request)).isInstanceOf(ExternalApiException.class);
    }
}
