package com.simonrowe.brainwave;

import com.simonrowe.brainwave.maths.MathsQuestion;
import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The maths round a child is playing now. Like a {@link Round} there is one per child, but it is
 * kept apart so that a spelling round and a maths round can both be half done. The questions are
 * kept in it, answers and all, because they are made up on the spot.
 */
@Document(MathsRound.COLLECTION)
public record MathsRound(@Id String childId, String roundId, Round.Kind kind, List<Item> items,
    int position, Instant startedAt) {

  public static final String COLLECTION = "maths_rounds";

  /** One question and the skill it practises. */
  public record Item(String skill, MathsQuestion question) {
  }

  public boolean finished() {
    return position >= items.size();
  }
}
