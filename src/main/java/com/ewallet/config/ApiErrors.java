package com.ewallet.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.ewallet.dto.ErrorCode;

/**
 * The errors an endpoint can return, for the OpenAPI document. INTERNAL_ERROR is always added, and
 * PAYLOAD_TOO_LARGE wherever there is a body.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrors {
    ErrorCode[] value();
}
