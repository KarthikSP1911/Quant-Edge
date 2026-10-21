package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

public class AlertNotFoundException extends ApiException {

    public AlertNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }
}
