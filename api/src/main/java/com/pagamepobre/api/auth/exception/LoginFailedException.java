package com.pagamepobre.api.auth.exception;

public class LoginFailedException extends RuntimeException {

    public LoginFailedException() {
        super("The credentials provided do not match any account");
    }
}
