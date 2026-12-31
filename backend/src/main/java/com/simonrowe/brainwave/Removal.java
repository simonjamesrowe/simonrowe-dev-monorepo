package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A child or a helper who was removed, by id only. A restore of an older backup would bring them
 * back, so {@link BrainwaveArchive} keeps this list and removes them again.
 */
@Document(Removal.COLLECTION)
public record Removal(@Id String id, Instant removedAt) {

  public static final String COLLECTION = "removals";
}
