package com.yunect.devflow.test.api;

import java.util.UUID;

/** Requester's own handling state; it does not change the review conclusion. */
public record TestReviewDisposition(UUID reviewId, long revision, boolean handled) {}
