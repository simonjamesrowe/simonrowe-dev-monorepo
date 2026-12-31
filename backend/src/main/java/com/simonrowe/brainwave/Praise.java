package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A "well done" from a grown-up, shown to the child once.
 *
 * @param signed what the child knows the grown-up as, which they chose when they sent it
 * @param seenAt when the child closed it, or null while it is waiting for them
 */
@Document(Praise.COLLECTION)
public record Praise(@Id String id, String childId, String signed, String text, Instant sentAt,
    Instant seenAt) {

  public static final String COLLECTION = "praise";
}
