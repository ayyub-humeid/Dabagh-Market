package com.supermarket.service;

/** A broken business rule. The message is Arabic and is shown to the user as is. */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
