package com.simonrowe.coparent.passkey;

import com.simonrowe.coparent.invitation.InvitationController;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Answers a passkey refusal with its code, in CoParent's usual error shape. Joining a family
 * raises them too: it asks for a fresh sign-in ({@code JoinProof}), and the app needs the
 * {@code sign_in_again} code to know to send the person to Auth0 rather than show an error.
 */
@RestControllerAdvice(assignableTypes = {PasskeyController.class, InvitationController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PasskeyExceptionHandler {

  @ExceptionHandler(PasskeyException.class)
  ResponseEntity<Map<String, Object>> refused(final PasskeyException exception) {
    return ResponseEntity.status(exception.status())
        .body(Map.of("code", exception.code(), "message", exception.getMessage()));
  }
}
