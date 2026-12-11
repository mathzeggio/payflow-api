package io.github.mathzeggio.payflow.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Canonical fingerprint of a create-payment request. Two requests with the
 * same Idempotency-Key are "the same" only if their fingerprints match;
 * otherwise the key was reused for a different payment and we return 409
 * instead of silently returning the wrong payment.
 */
final class RequestFingerprint {

    private RequestFingerprint() {
    }

    static String of(CreatePaymentCommand command) {
        String canonical = String.join("|",
                command.payerId(),
                command.payeeId(),
                Long.toString(command.money().amountMinor()),
                command.money().currency().name(),
                command.description() == null ? "" : command.description());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
