package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.dashboard.ThemeReport.ThemeCount;
import com.simonrowe.playlist.ListeningRecord;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

class ThemeReportServiceIntegrationTest extends AbstractIntegrationTest {

  private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
  private static final List<ThemeProperties.Theme> THEMES = List.of(
      new ThemeProperties.Theme("agents", "AI agents", "a"),
      new ThemeProperties.Theme("java", "Java & Spring", "j"),
      new ThemeProperties.Theme("other", "Other", "o"));

  @Autowired
  private MongoTemplate mongoTemplate;

  private ThemeReportService service;

  @BeforeEach
  @AfterEach
  void clean() {
    mongoTemplate.getCollection("aggregated_articles").drop();
    mongoTemplate.getCollection("article_summaries").drop();
    mongoTemplate.getCollection(ArticleTheme.COLLECTION).drop();
    mongoTemplate.getCollection(ListeningRecord.COLLECTION).drop();
    service = new ThemeReportService(new ThemeProperties(true, null, 0, 0, THEMES),
        mongoTemplate, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private void article(final String id, final String source, final List<String> themes) {
    mongoTemplate.insert(new Document("_id", id).append("title", id).append("sourceName", source),
        "aggregated_articles");
    if (themes != null) {
      mongoTemplate.insert(new Document("_id", id).append("themes", themes)
          .append("listVersion", "old").append("attempts", 0), ArticleTheme.COLLECTION);
    }
  }

  private void listened(final String id, final String type, final String last) {
    mongoTemplate.insert(new Document("_id", type + ":" + id).append("contentType", type)
        .append("contentId", id).append("lastListenedAt", Date.from(Instant.parse(last))),
        ListeningRecord.COLLECTION);
  }

  private void summarised(final String id, final String at) {
    mongoTemplate.insert(new Document("_id", id + "-s").append("articleId", id)
        .append("status", "READY").append("completedAt", Date.from(Instant.parse(at))),
        "article_summaries");
  }

  @Test
  void countsListenedArticlesByThemeWithTopSourcesAndOtherLast() {
    article("a1", "Claude Blog", List.of("agents", "java"));
    article("a2", "Claude Blog", List.of("agents"));
    article("a3", "Spring Blog", List.of("java"));
    article("a4", "InfoQ", List.of("other"));
    article("a5", "InfoQ", null);
    article("a6", "InfoQ", List.of("retired-theme"));
    for (String id : List.of("a1", "a2", "a3", "a4", "a5", "a6")) {
      listened(id, "ARTICLE_SUMMARY", "2026-11-20T10:00:00Z");
    }
    listened("blog-1", "BLOG", "2026-11-20T10:00:00Z");
    article("old", "InfoQ", List.of("agents"));
    listened("old", "ARTICLE_SUMMARY", "2026-09-01T10:00:00Z");

    ThemeReport.Breakdown listened = service.report(30).listened();

    assertThat(listened.total()).isEqualTo(6);
    // a5 was never tagged, and a6 only carries a theme that is no longer on the list.
    assertThat(listened.untagged()).isEqualTo(2);
    assertThat(listened.themes()).extracting(ThemeCount::key)
        .containsExactly("agents", "java", "other");
    assertThat(listened.themes().get(0).articles()).isEqualTo(2);
    assertThat(listened.themes().get(0).topSources()).containsExactly("Claude Blog");
    assertThat(listened.themes().get(1).topSources()).containsExactly("Claude Blog",
        "Spring Blog");
    assertThat(listened.themes().get(1).label()).isEqualTo("Java & Spring");
  }

  @Test
  void namesTheSourceOfArticlesWhoseIdsMongoStoresAsObjectIds() {
    ObjectId id = new ObjectId();
    mongoTemplate.insert(new Document("_id", id).append("title", "Real")
        .append("sourceName", "Claude Blog"), "aggregated_articles");
    mongoTemplate.insert(new Document("_id", id).append("themes", List.of("agents"))
        .append("listVersion", "v").append("attempts", 0), ArticleTheme.COLLECTION);
    listened(id.toHexString(), "ARTICLE_SUMMARY", "2026-11-20T10:00:00Z");

    assertThat(service.report(30).listened().themes()).singleElement()
        .satisfies(row -> assertThat(row.topSources()).containsExactly("Claude Blog"));
  }

  @Test
  void summarisedArticlesAreCountedOnceEachInTheirOwnBreakdown() {
    article("a1", "Claude Blog", List.of("agents"));
    summarised("a1", "2026-11-25T10:00:00Z");
    mongoTemplate.insert(new Document("_id", "a1-s2").append("articleId", "a1")
        .append("status", "READY").append("completedAt",
            Date.from(Instant.parse("2026-11-26T10:00:00Z"))), "article_summaries");
    summarised("a2", "2026-10-01T10:00:00Z");

    ThemeReport report = service.report(30);

    assertThat(report.summarised().total()).isEqualTo(1);
    assertThat(report.summarised().themes()).singleElement()
        .satisfies(row -> assertThat(row.articles()).isEqualTo(1));
    assertThat(report.listened().total()).isZero();
    assertThat(report.tagging()).isTrue();
    assertThat(report.days()).isEqualTo(30);
  }
}
