package com.quantedge.backend.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import tools.jackson.databind.exc.InvalidTypeIdException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unknownPolymorphicTypeIs400NamingTheType() {
        InvalidTypeIdException cause = InvalidTypeIdException.from(null, "Could not resolve type id", null, "NOPE");
        HttpMessageNotReadableException ex =
                new HttpMessageNotReadableException("JSON parse error", cause, mock(HttpInputMessage.class));

        ResponseEntity<Map<String, String>> response = handler.handleUnreadableBody(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("error", "Unknown type: NOPE");
    }

    @Test
    void malformedBodyIs400WithoutEchoingJacksonDetails() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "JSON parse error: Unexpected character in com.quantedge.backend.dto.request.BacktestRequest",
                new IllegalArgumentException("Unexpected character"),
                mock(HttpInputMessage.class));

        ResponseEntity<Map<String, String>> response = handler.handleUnreadableBody(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error")).doesNotContain("com.quantedge");
    }
}
