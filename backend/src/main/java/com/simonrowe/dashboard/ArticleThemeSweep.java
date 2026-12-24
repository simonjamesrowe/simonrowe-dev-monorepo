package com.simonrowe.dashboard;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.group;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.match;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.sort;

import com.simonrowe.summary.SummaryStatus;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tags summarised articles with themes, a bounded batch every ten minutes, newest summary first.
 *
 * <p>Only articles with a finished summary are tagged: the summary is what the model reads, and
 * every article that was listened to has one. A sweep rather than a hook on summarising, so the
 * backlog, a changed theme list and a model outage are all handled by the same loop; and not a
 * change unit, because a change unit must not call a model (see {@code V022}).
 *
 * <p>An article whose call fails is retried on later runs, up to
 * {@link ThemeProperties#maxAttempts()}, then left until the list changes. Three failures in a
 * row end the run: that is the model or the key, not the articles.
 */
@Component
public class ArticleThemeSweep {

  private static final Logger LOG = LoggerFactory.getLogger(ArticleThemeSweep.class);
  static final int MAX_THEMES = 2;
  private static final int CONSECUTIVE_FAILURES_TO_STOP = 3;

  private final ThemeProperties properties;
  private final ThemeClassifier classifier;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /**
   * Creates the sweep.
   *
   * @param properties theme settings
   * @param classifier picks themes
   * @param mongoTemplate where articles, summaries and themes live
   * @param clock the time source
   */
  public ArticleThemeSweep(
      final ThemeProperties properties,
      final ThemeClassifier classifier,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.properties = properties;
    this.classifier = classifier;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /** Runs one batch. Never throws: a failed run is retried by the next. */
  @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT10M")
  public void scheduledSweep() {
    if (!properties.enabled() || properties.themes().isEmpty()) {
      return;
    }
    try {
      int tagged = sweep();
      if (tagged > 0) {
        LOG.info("Article themes: tagged {} article(s)", tagged);
      }
    } catch (RuntimeException e) {
      LOG.warn("Article theme sweep failed: {}", e.getMessage());
    }
  }

  /**
   * Tags up to one batch of articles that have no themes under the current list.
   *
   * @return how many were tagged
   */
  public int sweep() {
    String version = properties.version();
    Set<String> settled = settled(version);
    int tagged = 0;
    int attempted = 0;
    int consecutiveFailures = 0;
    for (Document candidate : candidates()) {
      String articleId = ArticleTheme.idOf(candidate);
      if (articleId == null || settled.contains(articleId)) {
        continue;
      }
      Document article = mongoTemplate.findById(articleId, Document.class, "aggregated_articles");
      // Kept: summaries outlive pruned articles, and an article with no title is not worth a call.
      if (article == null || article.getString("title") == null) {
        continue;
      }
      if (attempted++ >= properties.batchSize()) {
        break;
      }
      Document summary = mongoTemplate.findById(candidate.get("summaryId"), Document.class,
          "article_summaries");
      String body = summary == null ? null : summary.getString("body");
      try {
        List<String> chosen = classifier.classify(article.getString("title"),
            article.getString("sourceName"), body, properties.themes());
        mongoTemplate.save(new ArticleTheme(articleId, keep(chosen), version, 0,
            properties.model(), clock.instant()));
        tagged++;
        consecutiveFailures = 0;
      } catch (RuntimeException e) {
        LOG.warn("Could not tag article {} with themes: {}", articleId, e.getMessage());
        recordFailure(articleId, version);
        if (++consecutiveFailures >= CONSECUTIVE_FAILURES_TO_STOP) {
          break;
        }
      }
    }
    return tagged;
  }

  /**
   * Keeps only keys on the list, without repeats, at most {@link #MAX_THEMES}. An answer with
   * nothing usable becomes {@code other}, so the article is settled rather than asked again.
   */
  List<String> keep(final List<String> chosen) {
    Set<String> kept = new LinkedHashSet<>();
    if (chosen != null) {
      for (String key : chosen) {
        String trimmed = key == null ? "" : key.trim().toLowerCase(Locale.ROOT);
        if (properties.has(trimmed) && kept.size() < MAX_THEMES) {
          kept.add(trimmed);
        }
      }
    }
    if (kept.size() > 1) {
      kept.remove(ThemeProperties.OTHER);
    }
    return kept.isEmpty() ? List.of(ThemeProperties.OTHER) : List.copyOf(kept);
  }

  /** Articles already tagged under this list, or given up on under it. */
  private Set<String> settled(final String version) {
    Query query = Query.query(Criteria.where("listVersion").is(version));
    query.fields().include("_id").include("themes").include("attempts");
    Set<String> settled = new HashSet<>();
    for (Document row : mongoTemplate.find(query, Document.class, ArticleTheme.COLLECTION)) {
      List<?> themes = row.getList("themes", Object.class);
      int attempts = row.getInteger("attempts", 0);
      if ((themes != null && !themes.isEmpty()) || attempts >= properties.maxAttempts()) {
        settled.add(ArticleTheme.idOf(row));
      }
    }
    return settled;
  }

  /**
   * One row per summarised article, with its latest summary's id, newest first.
   *
   * <p>This reads every READY summary on each run, deliberately. Bounding it by time (only
   * summaries since the last sweep) would break re-tagging: a change to the theme list must
   * reconsider every article, not just new ones. Summaries are made on demand, not for every
   * article, so the set is about a thousand documents and grows by a handful a day; grouping
   * that every ten minutes costs milliseconds. Revisit if it reaches the hundreds of thousands.
   */
  private List<Document> candidates() {
    Aggregation latest = newAggregation(
        match(Criteria.where("status").is(SummaryStatus.READY.name()).and("body").ne(null)),
        sort(Sort.Direction.DESC, "completedAt"),
        // Ids only: bodies are a couple of kilobytes each, and only one batch is ever read.
        group("articleId").first("_id").as("summaryId").first("completedAt").as("completedAt"),
        sort(Sort.Direction.DESC, "completedAt"));
    return new ArrayList<>(
        mongoTemplate.aggregate(latest, "article_summaries", Document.class).getMappedResults());
  }

  private void recordFailure(final String articleId, final String version) {
    // A failure under an older list starts the count again: the list changed, so try afresh.
    Query query = Query.query(Criteria.where("_id").is(articleId));
    Document existing = mongoTemplate.findOne(query, Document.class, ArticleTheme.COLLECTION);
    boolean sameList = existing != null && version.equals(existing.getString("listVersion"));
    int attempts = sameList ? existing.getInteger("attempts", 0) + 1 : 1;
    mongoTemplate.upsert(query, new Update()
            .set("themes", List.of())
            .set("listVersion", version)
            .set("attempts", attempts)
            .set("model", properties.model())
            .set("taggedAt", clock.instant()),
        ArticleTheme.COLLECTION);
  }
}
