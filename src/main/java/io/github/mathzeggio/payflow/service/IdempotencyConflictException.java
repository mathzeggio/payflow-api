package io.github.mathzeggio.payflow.service;

/** Same Idempotency-Key reused with a different payload. Maps to HTTP 409. */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String idempotencyKey) {
        super("Idempotency-Key '%s' was already used with a different request payload"
                .formatted(idempotencyKey));
    }
}
