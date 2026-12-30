package com.simonrowe.brainwave;

import com.simonrowe.brainwave.SkillRound.Item;
import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One timed practice paper in the shape of a Year 6 SATs paper, with everything asked and
 * answered, so that it can be looked back on. It is being sat until {@code finishedAt} is set.
 *
 * @param full whether it is as long as the real one, rather than a short go at it
 * @param endsAt when its time is up
 * @param right how many were right, once it is marked
 * @param points what it earned after the daily limit
 */
@Document(Paper.COLLECTION)
public record Paper(@Id String id, String familyId, String childId, Kind kind, boolean full,
    List<Asked> asked, Instant startedAt, Instant endsAt, Instant finishedAt, int right,
    int points, String day) {

  public static final String COLLECTION = "papers";

  /**
   * The papers. Each is asked at the real one's pace, but every question here is worth one mark,
   * and nothing in it comes from a real paper.
   */
  public enum Kind {
    GRAMMAR("Grammar and punctuation", 50, 45, 15, 14),
    READING("Reading", 36, 60, 12, 20),
    ARITHMETIC("Arithmetic", 36, 30, 12, 10),
    REASONING("Maths reasoning", 35, 40, 12, 14);

    private final String title;
    private final int questions;
    private final int minutes;
    private final int shortQuestions;
    private final int shortMinutes;

    Kind(final String title, final int questions, final int minutes, final int shortQuestions,
        final int shortMinutes) {
      this.title = title;
      this.questions = questions;
      this.minutes = minutes;
      this.shortQuestions = shortQuestions;
      this.shortMinutes = shortMinutes;
    }

    String title() {
      return title;
    }

    int questions(final boolean full) {
      return full ? questions : shortQuestions;
    }

    int minutes(final boolean full) {
      return full ? minutes : shortMinutes;
    }
  }

  /**
   * One question: a maths or grammar one, or one about a story.
   *
   * @param typed what has been answered so far, or null
   */
  public record Asked(Item item, String storyId, StoryQuestion question, String typed) {
  }
}
