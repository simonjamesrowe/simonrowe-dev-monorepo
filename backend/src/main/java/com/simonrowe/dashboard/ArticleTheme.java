package com.simonrowe.dashboard;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The themes picked for one aggregated article.
 *
 * <p>Its own collection, keyed by the article id, rather than a field on
 * {@code AggregatedArticle}, a record with many constructor call sites. Derived and cheap to
 * re-derive (the sweep re-tags anything missing), so it is not backed up.
 *
 * @param id the aggregated article id
 * @param themes one or two theme keys; empty while it has only failed
 * @param listVersion the {@link ThemeProperties#version()} the themes were picked against
 * @param attempts failed attempts under this list version
 * @param model the model that picked them
 * @param taggedAt when they were picked, or last attempted
 */
@Document(collection = ArticleTheme.COLLECTION)
public record ArticleTheme(
    @Id String id,
    List<String> themes,
    String listVersion,
    int attempts,
    String model,
    Instant taggedAt
) {

  public static final String COLLECTION = "article_themes";

  /**
   * The id of a raw row, as text. Spring Data stores a {@code String} id that looks like an
   * {@code ObjectId} as one, so {@code getString("_id")} throws on every real article.
   *
   * @param row a row read as a plain document
   * @return its id, or null when it has none
   */
  static String idOf(final org.bson.Document row) {
    Object id = row.get("_id");
    return id == null ? null : id.toString();
  }
}
