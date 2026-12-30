package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One answer, exactly as typed. Never changed once written.
 *
 * @param id round, position and go, so the same answer sent twice is one row
 * @param go 1 for the first try, 2 for the second look
 * @param objective the curriculum objective the word practises
 * @param points what it earned after the daily limit
 */
@Document(Attempt.COLLECTION)
public record Attempt(@Id String id, String familyId, String childId, String roundId, int position,
    int go, Round.Kind kind, String wordId, String objective, String typed, boolean right,
    int points, String day, Instant at) {

  public static final String COLLECTION = "attempts";

  static String id(final String roundId, final int position, final int go) {
    return "%s:%d:%d".formatted(roundId, position, go);
  }
}
