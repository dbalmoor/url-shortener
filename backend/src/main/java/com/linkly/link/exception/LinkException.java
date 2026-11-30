package com.linkly.link.exception;

import org.springframework.http.HttpStatus;

public class LinkException extends RuntimeException {

    private final HttpStatus status;

    public LinkException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
