package com.simonrowe.brainwave;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * What a child knows about one word: needed, got, or shiny.
 *
 * <p>Nothing a child has won is ever taken away. A miss on a word they have got brings it back
 * tomorrow and restarts the two-week wait for shiny, but the sticker stays in the album.
 *
 * @param provenOn the day the current two-week wait started, or null after a miss
 * @param dueOn when the word should come back, or null if it is not waiting
 * @param lastRightOn the last day it was right first go
 * @param lastAttempt the attempt this state already includes, so none is counted twice
 */
@Document(Sticker.COLLECTION)
public record Sticker(@Id String id, String familyId, String childId, String wordId, State state,
    String provenOn, String dueOn, String lastRightOn, int misses, Instant firstSeenAt,
    Instant lastSeenAt, String lastAttempt) {

  public static final String COLLECTION = "stickers";
  /** How long a word must stay known before its sticker turns shiny. */
  static final int SHINY_AFTER_DAYS = 14;
  /** How long before a shiny word is checked once more. */
  static final int SHINY_CHECK_DAYS = 42;

  /** Need, then got, then shiny. */
  public enum State {
    NEED, GOT, SHINY
  }

  static String id(final String childId, final String wordId) {
    return childId + ":" + wordId;
  }

  static Sticker needed(final String familyId, final String childId, final String wordId,
      final Instant now) {
    return new Sticker(id(childId, wordId), familyId, childId, wordId, State.NEED, null, null,
        null, 0, now, now, null);
  }

  /** The state after a first go. A second look changes nothing: the word still comes back. */
  Sticker after(final boolean right, final LocalDate today, final Instant now,
      final String attempt) {
    if (!right) {
      return new Sticker(id, familyId, childId, wordId, state, null, today.plusDays(1).toString(),
          lastRightOn, misses + 1, firstSeenAt, now, attempt);
    }
    if (state == State.SHINY) {
      return with(State.SHINY, today, today.plusDays(SHINY_CHECK_DAYS), today, now, attempt);
    }
    if (state == State.NEED || provenOn == null) {
      return with(State.GOT, today, today.plusDays(SHINY_AFTER_DAYS), today, now, attempt);
    }
    final LocalDate proven = LocalDate.parse(provenOn);
    return today.isBefore(proven.plusDays(SHINY_AFTER_DAYS))
        ? with(State.GOT, proven, proven.plusDays(SHINY_AFTER_DAYS), today, now, attempt)
        : with(State.SHINY, today, today.plusDays(SHINY_CHECK_DAYS), today, now, attempt);
  }

  private Sticker with(final State next, final LocalDate proven, final LocalDate due,
      final LocalDate today, final Instant now, final String attempt) {
    return new Sticker(id, familyId, childId, wordId, next, proven.toString(), due.toString(),
        today.toString(), misses, firstSeenAt, now, attempt);
  }
}
