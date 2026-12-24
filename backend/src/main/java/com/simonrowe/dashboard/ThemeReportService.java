package com.simonrowe.dashboard;

import com.simonrowe.dashboard.ThemeReport.Breakdown;
import com.simonrowe.dashboard.ThemeReport.ThemeCount;
import com.simonrowe.playlist.ListeningRecord;
import com.simonrowe.playlist.PlaylistContentType;
import com.simonrowe.summary.SummaryStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Builds the themes panel from {@link ArticleTheme}, listening history and summaries. */
@Service
public class ThemeReportService {

  static final int TOP_SOURCES = 3;

  private final ThemeProperties properties;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param properties theme settings
   * @param mongoTemplate where everything lives
   * @param clock the time source
   */
  public ThemeReportService(
      final ThemeProperties properties,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.properties = properties;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /**
   * The last {@code days} days.
   *
   * @param days how far back, already clamped by the caller
   * @return the report
   */
  public ThemeReport report(final int days) {
    Instant now = clock.instant();
    Instant from = now.minus(Duration.ofDays(days));

    Query listenedQuery = Query.query(Criteria.where("contentType")
        .is(PlaylistContentType.ARTICLE_SUMMARY.name()).and("lastListenedAt").gte(from));
    listenedQuery.fields().include("contentId");
    Set<String> listened = new LinkedHashSet<>();
    for (Document row
        : mongoTemplate.find(listenedQuery, Document.class, ListeningRecord.COLLECTION)) {
      listened.add(row.getString("contentId"));
    }

    Query summarisedQuery = Query.query(Criteria.where("status").is(SummaryStatus.READY.name())
        .and("completedAt").gte(from));
    summarisedQuery.fields().include("articleId");
    Set<String> summarised = new LinkedHashSet<>();
    for (Document row : mongoTemplate.find(summarisedQuery, Document.class, "article_summaries")) {
      summarised.add(row.getString("articleId"));
    }

    Set<String> all = new LinkedHashSet<>(listened);
    all.addAll(summarised);
    all.remove(null);
    Map<String, List<String>> themes = themesOf(all);
    Map<String, String> sources = sourcesOf(all);

    return new ThemeReport(properties.enabled(), days,
        breakdown(listened, themes, sources), breakdown(summarised, themes, sources), now);
  }

  Breakdown breakdown(final Collection<String> articleIds, final Map<String, List<String>> themes,
      final Map<String, String> sources) {
    Map<String, Long> counts = new HashMap<>();
    Map<String, Map<String, Long>> bySource = new HashMap<>();
    long untagged = 0;
    long total = 0;
    for (String id : articleIds) {
      if (id == null) {
        continue;
      }
      total++;
      List<String> keys = themes.getOrDefault(id, List.of());
      if (keys.isEmpty()) {
        untagged++;
        continue;
      }
      String source = sources.get(id);
      for (String key : keys) {
        counts.merge(key, 1L, Long::sum);
        if (source != null) {
          bySource.computeIfAbsent(key, k -> new HashMap<>()).merge(source, 1L, Long::sum);
        }
      }
    }
    List<ThemeCount> rows = new ArrayList<>();
    for (ThemeProperties.Theme theme : properties.themes()) {
      Long count = counts.get(theme.key());
      if (count == null) {
        continue;
      }
      List<String> top = bySource.getOrDefault(theme.key(), Map.of()).entrySet().stream()
          .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
              .thenComparing(Map.Entry.comparingByKey()))
          .limit(TOP_SOURCES)
          .map(Map.Entry::getKey)
          .toList();
      rows.add(new ThemeCount(theme.key(), theme.label(), count, top));
    }
    rows.sort(Comparator.comparing((ThemeCount row) -> ThemeProperties.OTHER.equals(row.key()))
        .thenComparing(Comparator.comparingLong(ThemeCount::articles).reversed()));
    return new Breakdown(total, untagged, List.copyOf(rows));
  }

  /**
   * Each article's themes that are still on the list. A tag made under an older list still
   * counts for the keys it shares with this one, so changing the list does not blank the panel
   * while the sweep re-tags.
   */
  private Map<String, List<String>> themesOf(final Collection<String> ids) {
    Map<String, List<String>> themes = new HashMap<>();
    if (ids.isEmpty()) {
      return themes;
    }
    Query query = Query.query(Criteria.where("_id").in(ids));
    for (ArticleTheme row : mongoTemplate.find(query, ArticleTheme.class)) {
      List<String> current = row.themes() == null ? List.of()
          : row.themes().stream().filter(properties::has).toList();
      themes.put(row.id(), current);
    }
    return themes;
  }

  private Map<String, String> sourcesOf(final Collection<String> ids) {
    Map<String, String> sources = new HashMap<>();
    if (ids.isEmpty()) {
      return sources;
    }
    Query query = Query.query(Criteria.where("_id").in(ids));
    query.fields().include("sourceName");
    for (Document row : mongoTemplate.find(query, Document.class, "aggregated_articles")) {
      sources.put(ArticleTheme.idOf(row), row.getString("sourceName"));
    }
    return sources;
  }
}
