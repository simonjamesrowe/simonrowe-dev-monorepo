package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** What a helper told the owner about the game. The name is copied in, so it outlives them. */
@Document(Feedback.COLLECTION)
public record Feedback(@Id String id, String familyId, String name, String text, Instant at) {

  public static final String COLLECTION = "feedback";
}
