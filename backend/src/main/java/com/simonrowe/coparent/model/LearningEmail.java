package com.simonrowe.coparent.model;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * What one member has had, and wants, of the weekly learning email. There is no row until the
 * first email goes or somebody turns it off, and everyone starts with it on.
 *
 * @param id the parent's or viewer's own id
 * @param off whether they have turned it off
 * @param lastWeek the day of the last one, which is what stops a second going the same week
 */
@Document(LearningEmail.COLLECTION)
public record LearningEmail(@Id ObjectId id, ObjectId familyId, boolean off, String lastWeek) {

  public static final String COLLECTION = "learning_emails";
}
