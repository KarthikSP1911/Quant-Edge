package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

public class InvalidBacktestRequestException extends ApiException {

    public InvalidBacktestRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
