package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The story a child is reading now, with the few questions chosen for this reading. One per child,
 * beside their spelling and maths rounds. The questions are kept in it with their choices already
 * shuffled, so they stay put when the page is opened again.
 */
@Document(ReadingRound.COLLECTION)
public record ReadingRound(@Id String childId, String roundId, String storyId,
    List<StoryQuestion> questions, int position, Instant startedAt) {

  public static final String COLLECTION = "reading_rounds";

  public boolean finished() {
    return position >= questions.size();
  }
}
