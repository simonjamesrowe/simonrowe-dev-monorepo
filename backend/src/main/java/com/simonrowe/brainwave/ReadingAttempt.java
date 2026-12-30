package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One answer to a question about a story. Never changed once written. Which stories a child has
 * read, and which questions to ask next, are worked out from these, so there is no second record
 * that could disagree.
 *
 * @param id round, position and go, so the same answer sent twice is one row
 * @param title the story's, so a grown-up can still tell which it was if it is ever removed
 * @param number the question's number in its story
 * @param question what was asked, in words, for a grown-up
 * @param typed what was answered, in words, or null when the child asked to be shown
 * @param points what it earned after the daily limit
 */
@Document(ReadingAttempt.COLLECTION)
public record ReadingAttempt(@Id String id, String familyId, String childId, String roundId,
    int position, int go, String storyId, String title, int number, StoryQuestion.Type type,
    String question, String answer, String typed, boolean right, int points, String day,
    Instant at) {

  public static final String COLLECTION = "reading_attempts";
}
