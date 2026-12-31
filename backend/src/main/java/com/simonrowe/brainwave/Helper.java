package com.simonrowe.brainwave;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Another grown-up the owner has let in. There is nothing to accept: whoever signs in with this
 * address, once it is verified, is this helper.
 *
 * @param email in lower case, and on one row only, so an address always means one family
 * @param seenOn the last day they opened the grown-ups' pages, or null
 * @param emailedAt when the email about it was last sent, or null if it never has been
 */
@Document(Helper.COLLECTION)
public record Helper(@Id String id, String familyId, String email, String name, Instant addedAt,
    String seenOn, Instant emailedAt) {

  public static final String COLLECTION = "helpers";
}
