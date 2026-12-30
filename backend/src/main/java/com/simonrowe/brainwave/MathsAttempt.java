package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One answer to a maths question, exactly as typed. Never changed once written.
 *
 * @param id round, position and go, so the same answer sent twice is one row
 * @param question what was asked, which exists nowhere else once the round has been replaced
 * @param typed what was typed, or null when the child asked to be shown how
 * @param points what it earned after the daily limit
 */
@Document(MathsAttempt.COLLECTION)
public record MathsAttempt(@Id String id, String familyId, String childId, String roundId,
    int position, int go, Round.Kind kind, String skill, String question, String answer,
    String typed, boolean right, int points, String day, Instant at) {

  public static final String COLLECTION = "maths_attempts";
}
