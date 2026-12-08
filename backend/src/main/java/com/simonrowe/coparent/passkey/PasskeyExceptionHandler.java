package com.simonrowe.coparent.passkey;

import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Answers a passkey refusal with its code, in CoParent's usual error shape. */
@RestControllerAdvice(assignableTypes = PasskeyController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PasskeyExceptionHandler {

  @ExceptionHandler(PasskeyException.class)
  ResponseEntity<Map<String, Object>> refused(final PasskeyException exception) {
    return ResponseEntity.status(exception.status())
        .body(Map.of("code", exception.code(), "message", exception.getMessage()));
  }
}
