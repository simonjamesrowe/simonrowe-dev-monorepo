package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One household, owned by the grown-up who signed in.
 *
 * @param ownerEmail where helpers' feedback goes, taken from the owner's own sign-in, or null
 * @param ownerName how the owner signs the emails to helpers, or null until they have sent one
 */
@Document(Family.COLLECTION)
public record Family(@Id String id, String ownerSubject, String ownerEmail, String ownerName,
    String reminderEmail, Instant createdAt) {

  public static final String COLLECTION = "families";

  /** Where to write to the owner, or null. */
  String contact() {
    return ownerEmail == null ? reminderEmail : ownerEmail;
  }
}
