package com.zodiakk.analyticservice.integration.config;

import feign.Request;
import feign.RetryableException;
import feign.Retryer;

/**
 * Retries only idempotent GET calls. Assessment and explanation POSTs are not repeated.
 */
public final class IdempotentGetRetryer implements Retryer {

    private final Retryer.Default delegate = new Retryer.Default(200, 500, 2);

    @Override
    public void continueOrPropagate(RetryableException exception) {
        if (exception.method() != Request.HttpMethod.GET) {
            throw exception;
        }
        delegate.continueOrPropagate(exception);
    }

    @Override
    public Retryer clone() {
        return new IdempotentGetRetryer();
    }
}
