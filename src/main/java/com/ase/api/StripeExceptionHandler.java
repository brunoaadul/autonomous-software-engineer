package com.ase.api;

import com.stripe.exception.StripeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class StripeExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(StripeExceptionHandler.class);

    @ExceptionHandler(StripeException.class)
    public ResponseEntity<Map<String, String>> handleStripeException(StripeException exception) {
        LOGGER.error("Stripe operation failed.", exception);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of(
                "error", "BILLING_PROVIDER_ERROR",
                "message", "The payment provider request failed."));
    }
}
