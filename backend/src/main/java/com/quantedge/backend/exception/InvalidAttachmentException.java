package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

public class InvalidAttachmentException extends ApiException {

    public InvalidAttachmentException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
