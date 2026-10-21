package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

public class AlertLimitExceededException extends ApiException {

    public AlertLimitExceededException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
