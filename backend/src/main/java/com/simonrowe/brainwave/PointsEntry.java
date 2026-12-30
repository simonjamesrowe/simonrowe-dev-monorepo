package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One line of the points ledger. Lines are only ever added, by the server, and every total is
 * added up from them, so a total can never disagree with what earned it.
 *
 * @param id what earned it, so nothing can be paid for twice
 * @param week the Monday the league week started
 */
@Document(PointsEntry.COLLECTION)
public record PointsEntry(@Id String id, String familyId, String childId, int points,
    String reason, String day, String week, Instant at) {

  public static final String COLLECTION = "points";
}
