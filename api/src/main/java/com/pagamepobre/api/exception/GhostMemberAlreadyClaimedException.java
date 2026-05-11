package com.pagamepobre.api.exception;

public class GhostMemberAlreadyClaimedException extends RuntimeException {
    public GhostMemberAlreadyClaimedException(String message) {
        super(message);
    }
}
