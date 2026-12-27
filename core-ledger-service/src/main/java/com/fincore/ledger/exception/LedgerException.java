package com.fincore.ledger.exception;

import org.springframework.http.HttpStatus;

public class LedgerException extends RuntimeException {

    private final String errorCode;
    private final HttpStatus status;

    public LedgerException(String errorCode, String message, HttpStatus status) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
