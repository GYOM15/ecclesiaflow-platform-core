package com.ecclesiaflow.platform.upload.events;

import com.ecclesiaflow.platform.upload.UploadRejectedException;

/** Refused uploads, published by an aspect around the sanitizers, which never log: the module's boundary does. */
public final class UploadEvents {

    private UploadEvents() {
    }

    /** Carries the reason only: never the file, its name or who sent it. */
    public record Rejected(UploadRejectedException.Reason reason) {
    }
}
