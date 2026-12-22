package com.logscope.exception;

public class AlertRuleNameAlreadyExistsException extends RuntimeException {

    public AlertRuleNameAlreadyExistsException(String message) {
        super(message);
    }
}
