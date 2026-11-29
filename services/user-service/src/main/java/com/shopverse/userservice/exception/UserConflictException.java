package com.shopverse.userservice.exception;

public class UserConflictException extends IllegalStateException {

    public UserConflictException(String message) {
        super(message);
    }
}
