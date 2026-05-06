package com.pagamepobre.api.exception;

public class DisplayNameTakenException extends RuntimeException {
    public DisplayNameTakenException(String message) {
        super(message);
    }
}
