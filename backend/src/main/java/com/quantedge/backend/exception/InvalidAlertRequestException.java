package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

public class InvalidAlertRequestException extends ApiException {

    public InvalidAlertRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
