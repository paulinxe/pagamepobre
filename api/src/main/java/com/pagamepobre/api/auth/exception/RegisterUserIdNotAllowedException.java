package com.pagamepobre.api.auth.exception;

public class RegisterUserIdNotAllowedException extends IllegalArgumentException {

    public RegisterUserIdNotAllowedException() {
        super("userId must not be provided for new-user registration");
    }
}
