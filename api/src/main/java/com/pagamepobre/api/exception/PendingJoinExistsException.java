package com.pagamepobre.api.exception;

public class PendingJoinExistsException extends RuntimeException {
    public PendingJoinExistsException(String message) {
        super(message);
    }
}
