package com.sehatii.shared;

/**
 * 404 NOT_FOUND: an unknown resource, or one the caller may not see (CV-09.2; permissions 1.8, section 3). The
 * ownership pattern throws it, so nobody learns what exists: a service loads the record, and if the caller doesn't
 * own it, answers exactly as if it didn't exist ({@link Caller#requireOwner(long)}).
 */
public class NotFoundException extends CodedException {

    public NotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}
