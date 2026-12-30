package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** One household, owned by the grown-up who signed in. */
@Document(Family.COLLECTION)
public record Family(@Id String id, String ownerSubject, String reminderEmail, Instant createdAt) {

  public static final String COLLECTION = "families";
}
