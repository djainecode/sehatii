package com.sehatii.notification.internal.delivery;

/**
 * A render error: the message can't be built (a recipient, an appointment or a link gone, an unverified email, a text
 * that doesn't exist). The attempt records it as a failed attempt, as job catalog 1.2 says for JB-01. Its text is
 * ours and holds no personal data: it goes into {@code last_error} and the log (log 16.9).
 */
final class RenderException extends RuntimeException {

    RenderException(String message) {
        super(message);
    }
}
