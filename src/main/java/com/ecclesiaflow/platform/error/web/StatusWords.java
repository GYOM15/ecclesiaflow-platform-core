package com.ecclesiaflow.platform.error.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * What an error body calls a status. Installed apps read the code for as long as they live, so Spring renaming a
 * constant must change neither word: it did for 413 and 422 in version 7.
 */
final class StatusWords {

    private StatusWords() {
    }

    static String code(HttpStatusCode status) {
        return switch (status.value()) {
            case 413 -> "PAYLOAD_TOO_LARGE";
            case 422 -> "UNPROCESSABLE_ENTITY";
            default -> {
                HttpStatus known = HttpStatus.resolve(status.value());
                yield known != null ? known.name() : "HTTP_" + status.value();
            }
        };
    }

    static String reason(HttpStatusCode status) {
        return switch (status.value()) {
            case 413 -> "Payload Too Large";
            case 422 -> "Unprocessable Entity";
            default -> {
                HttpStatus known = HttpStatus.resolve(status.value());
                yield known != null ? known.getReasonPhrase() : "Error";
            }
        };
    }
}
