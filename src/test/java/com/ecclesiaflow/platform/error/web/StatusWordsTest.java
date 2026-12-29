package com.ecclesiaflow.platform.error.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatusCode;

import static org.assertj.core.api.Assertions.assertThat;

class StatusWordsTest {

    /** Read by apps already installed: a line of this list never changes, whatever Spring calls the status next. */
    @ParameterizedTest
    @DisplayName("a status keeps the code clients know it by")
    @CsvSource({
            "400, BAD_REQUEST",
            "401, UNAUTHORIZED",
            "402, PAYMENT_REQUIRED",
            "403, FORBIDDEN",
            "404, NOT_FOUND",
            "405, METHOD_NOT_ALLOWED",
            "406, NOT_ACCEPTABLE",
            "408, REQUEST_TIMEOUT",
            "409, CONFLICT",
            "410, GONE",
            "411, LENGTH_REQUIRED",
            "412, PRECONDITION_FAILED",
            "413, PAYLOAD_TOO_LARGE",
            "414, URI_TOO_LONG",
            "415, UNSUPPORTED_MEDIA_TYPE",
            "422, UNPROCESSABLE_ENTITY",
            "423, LOCKED",
            "425, TOO_EARLY",
            "428, PRECONDITION_REQUIRED",
            "429, TOO_MANY_REQUESTS",
            "431, REQUEST_HEADER_FIELDS_TOO_LARGE",
            "500, INTERNAL_SERVER_ERROR",
            "501, NOT_IMPLEMENTED",
            "502, BAD_GATEWAY",
            "503, SERVICE_UNAVAILABLE",
            "504, GATEWAY_TIMEOUT",
            "599, HTTP_599"
    })
    void keepsItsCode(int status, String code) {
        assertThat(StatusWords.code(HttpStatusCode.valueOf(status))).isEqualTo(code);
    }

    @ParameterizedTest
    @DisplayName("a status keeps its words")
    @CsvSource({"404, Not Found", "413, Payload Too Large", "422, Unprocessable Entity", "599, Error"})
    void keepsItsWords(int status, String reason) {
        assertThat(StatusWords.reason(HttpStatusCode.valueOf(status))).isEqualTo(reason);
    }
}
