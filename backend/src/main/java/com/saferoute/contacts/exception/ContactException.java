package com.saferoute.contacts.exception;

import org.springframework.http.HttpStatus;

public class ContactException extends RuntimeException {

    private final HttpStatus status;

    public ContactException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
