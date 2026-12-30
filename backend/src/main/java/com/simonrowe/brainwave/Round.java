package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The round a child is playing now. There is one per child, so starting another replaces it and
 * an answer to the old one is refused; that is what keeps a second tab from scoring twice.
 *
 * @param childId also the document's id
 * @param position the item being asked; equal to the number of items once finished
 */
@Document(Round.COLLECTION)
public record Round(@Id String childId, String roundId, Kind kind, List<Item> items, int position,
    Instant startedAt) {

  public static final String COLLECTION = "rounds";

  /** Practice corrects as it goes. A test, like the school's, says nothing until the end. */
  public enum Kind {
    PRACTICE, TEST
  }

  /** One word in the round and why it was chosen. */
  public record Item(String wordId, RoundPlanner.Why why) {
  }

  /** Whether every item has been asked. */
  public boolean finished() {
    return position >= items.size();
  }
}
