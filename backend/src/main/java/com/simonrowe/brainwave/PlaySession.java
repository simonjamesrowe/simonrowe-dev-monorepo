package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A laptop a grown-up has set up, or a child playing on one. Only the token's SHA-256 is stored.
 *
 * @param childId the child playing, or null for the laptop itself
 * @param deviceId the laptop a child is playing on, or null for the laptop itself
 * @param label what the grown-up called the laptop
 */
@Document(PlaySession.COLLECTION)
public record PlaySession(@Id String tokenHash, String sessionId, String familyId, String childId,
    String deviceId, String label, Instant createdAt, Instant expiresAt) {

  public static final String COLLECTION = "sessions";
}
