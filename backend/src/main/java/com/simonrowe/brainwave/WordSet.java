package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The words a child's school gave out, as confirmed by a grown-up.
 *
 * @param addedOn the London date it was added, as {@code yyyy-MM-dd}. Dates are stored as text
 *     throughout, because a stored date would be shifted by the server's own time zone.
 */
@Document(WordSet.COLLECTION)
public record WordSet(@Id String id, String familyId, String childId, List<String> words,
    String addedOn, Instant addedAt) {

  public static final String COLLECTION = "word_sets";
}
