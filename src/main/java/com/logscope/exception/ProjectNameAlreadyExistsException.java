package com.logscope.exception;

public class ProjectNameAlreadyExistsException extends RuntimeException {

    public ProjectNameAlreadyExistsException(String message) {
        super(message);
    }
}
