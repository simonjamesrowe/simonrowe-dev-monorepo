package com.simonrowe.brainwave;

import java.time.DayOfWeek;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A child who plays. Deliberately only a nickname, an animal and a school year: no surname,
 * birthday, email address or photo is ever asked for.
 *
 * @param pictureHash the three secret pictures, hashed
 * @param scanDay the day the school gives out new words
 */
@Document(Child.COLLECTION)
public record Child(@Id String id, String familyId, String nickname, String mascot, int year,
    String pictureHash, DayOfWeek scanDay, Instant createdAt) {

  public static final String COLLECTION = "children";

  /** The curriculum's own grouping: Years 3 and 4 share a word list, and so do 5 and 6. */
  public String band() {
    return year <= 4 ? WordBook.LOWER : WordBook.UPPER;
  }
}
