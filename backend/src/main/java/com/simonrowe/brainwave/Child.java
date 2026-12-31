package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A child who plays. Deliberately only a nickname, an animal and a school year: no surname,
 * birthday, email address or photo is ever asked for.
 *
 * @param pictureHash the three secret pictures, hashed. Null until the child has chosen them
 * @param scanDay the day the school gives out new words
 * @param stopsAt when the game stops each evening, such as 19:30, or null when it does not
 * @param topic what a grown-up has chosen for them to practise next, or null
 * @param coparentChildId the child in CoParent whose family sees how this one is getting on, or
 *     null when the owner has not linked them
 */
@Document(Child.COLLECTION)
public record Child(@Id String id, String familyId, String nickname, String mascot, int year,
    String pictureHash, DayOfWeek scanDay, Instant createdAt,
    String stopsAt, Topic topic, String coparentChildId) {

  public static final String COLLECTION = "children";
  private static final LocalTime OPENS = LocalTime.of(5, 0);

  /** A child nobody in CoParent sees, which is how every child and every copy of one starts. */
  public Child(final String id, final String familyId, final String nickname, final String mascot,
      final int year, final String pictureHash, final DayOfWeek scanDay, final Instant createdAt,
      final String stopsAt, final Topic topic) {
    this(id, familyId, nickname, mascot, year, pictureHash, scanDay, createdAt, stopsAt, topic,
        null);
  }

  /**
   * Something chosen by a grown-up.
   *
   * @param key a maths or grammar skill, or a spelling pattern
   * @param name what it is called on the screen
   */
  public record Topic(Subject subject, String key, String name) {
  }

  /** Whether the child still has to choose their secret pictures. */
  public boolean choosing() {
    return pictureHash == null;
  }

  /** Whether it is after this child's finishing time. The game opens again early next morning. */
  boolean closed(final Clock clock) {
    if (stopsAt == null) {
      return false;
    }
    final LocalTime now = LocalTime.now(clock.withZone(SchoolDay.LONDON));
    return !now.isBefore(LocalTime.parse(stopsAt)) || now.isBefore(OPENS);
  }

  /** The curriculum's own grouping: Years 3 and 4 share a word list, and so do 5 and 6. */
  public String band() {
    return year <= 4 ? WordBook.LOWER : WordBook.UPPER;
  }
}
