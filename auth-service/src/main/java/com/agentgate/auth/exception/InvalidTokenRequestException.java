package com.agentgate.auth.exception;

import org.springframework.http.HttpStatus;

public class InvalidTokenRequestException extends RuntimeException {

    private final HttpStatus status;

    public InvalidTokenRequestException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}