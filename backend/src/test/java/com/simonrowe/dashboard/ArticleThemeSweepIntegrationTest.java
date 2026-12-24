package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** The sweep against a real Mongo, with a fake classifier standing in for the model. */
class ArticleThemeSweepIntegrationTest extends AbstractIntegrationTest {

  private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
  private static final List<ThemeProperties.Theme> THEMES = List.of(
      new ThemeProperties.Theme("agents", "AI agents", "agents and coding assistants"),
      new ThemeProperties.Theme("java", "Java & Spring", "the JVM"),
      new ThemeProperties.Theme("other", "Other", "anything else"));

  @Autowired
  private MongoTemplate mongoTemplate;

  private final List<String> asked = new ArrayList<>();
  private Function<String, List<String>> answers = title -> List.of("agents");

  @BeforeEach
  @AfterEach
  void clean() {
    mongoTemplate.getCollection("aggregated_articles").drop();
    mongoTemplate.getCollection("article_summaries").drop();
    mongoTemplate.getCollection(ArticleTheme.COLLECTION).drop();
    asked.clear();
  }

  private ArticleThemeSweep sweep(final List<ThemeProperties.Theme> themes, final int batch) {
    ThemeProperties properties = new ThemeProperties(true, "test-model", batch, 3, themes);
    ThemeClassifier classifier = (title, source, summary, list) -> {
      asked.add(title + "|" + summary);
      return answers.apply(title);
    };
    return new ArticleThemeSweep(properties, classifier, mongoTemplate,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private void summarised(final String articleId, final String completedAt) {
    mongoTemplate.insert(new Document("_id", articleId).append("title", "Title " + articleId)
        .append("sourceName", "Claude Blog"), "aggregated_articles");
    summary(articleId + "-s", articleId, completedAt, "Summary of " + articleId);
  }

  private void summary(final String id, final String articleId, final String completedAt,
      final String body) {
    mongoTemplate.insert(new Document("_id", id).append("articleId", articleId)
        .append("status", "READY").append("body", body)
        .append("completedAt", Date.from(Instant.parse(completedAt))), "article_summaries");
  }

  private ArticleTheme theme(final String articleId) {
    return mongoTemplate.findById(articleId, ArticleTheme.class);
  }

  @Test
  void tagsNewestSummariesFirstUpToTheBatchAndRecordsTheListVersion() {
    summarised("a1", "2026-11-20T10:00:00Z");
    summarised("a2", "2026-11-27T10:00:00Z");
    summarised("a3", "2026-11-25T10:00:00Z");
    ArticleThemeSweep sweep = sweep(THEMES, 2);

    assertThat(sweep.sweep()).isEqualTo(2);

    assertThat(asked).containsExactly("Title a2|Summary of a2", "Title a3|Summary of a3");
    ArticleTheme a2 = theme("a2");
    assertThat(a2.themes()).containsExactly("agents");
    assertThat(a2.listVersion())
        .isEqualTo(new ThemeProperties(true, null, 0, 0, THEMES).version());
    assertThat(a2.model()).isEqualTo("test-model");
    assertThat(theme("a1")).isNull();
  }

  @Test
  void neverAsksTwiceUnderTheSameListButReTagsWhenTheListChanges() {
    summarised("a1", "2026-11-20T10:00:00Z");
    sweep(THEMES, 20).sweep();
    assertThat(sweep(THEMES, 20).sweep()).isZero();
    assertThat(asked).hasSize(1);

    List<ThemeProperties.Theme> reworded = List.of(
        new ThemeProperties.Theme("agents", "AI agents", "agents, assistants and MCP"),
        THEMES.get(1), THEMES.get(2));
    assertThat(sweep(reworded, 20).sweep()).isEqualTo(1);
    assertThat(asked).hasSize(2);
  }

  @Test
  void settlesArticlesWhoseIdsMongoStoresAsObjectIds() {
    // How every production row is stored: Spring Data turns a 24-character hex id into one.
    ObjectId id = new ObjectId();
    mongoTemplate.insert(new Document("_id", id).append("title", "Real")
        .append("sourceName", "Claude Blog"), "aggregated_articles");
    summary("s1", id.toHexString(), "2026-11-20T10:00:00Z", "A summary");

    assertThat(sweep(THEMES, 20).sweep()).isEqualTo(1);
    assertThat(sweep(THEMES, 20).sweep()).isZero();

    assertThat(asked).containsExactly("Real|A summary");
    assertThat(mongoTemplate.getCollection(ArticleTheme.COLLECTION)
        .countDocuments(new Document("_id", id))).isEqualTo(1);
  }

  @Test
  void readsTheLatestSummaryOfAnArticleSummarisedTwice() {
    summarised("a1", "2026-11-20T10:00:00Z");
    summary("a1-v2", "a1", "2026-11-26T10:00:00Z", "Newer summary of a1");

    sweep(THEMES, 20).sweep();

    assertThat(asked).containsExactly("Title a1|Newer summary of a1");
  }

  @Test
  void keepsOnlyKeysOnTheListAtMostTwoAndOtherOnlyAlone() {
    ArticleThemeSweep sweep = sweep(THEMES, 20);

    assertThat(sweep.keep(List.of(" Java ", "invented", "java", "agents", "other")))
        .containsExactly("java", "agents");
    assertThat(sweep.keep(List.of("java", "other"))).containsExactly("java");
    assertThat(sweep.keep(List.of("invented"))).containsExactly("other");
    assertThat(sweep.keep(null)).containsExactly("other");
  }

  @Test
  void failedArticleIsRetriedThenGivenUpOnAndThreeFailuresEndTheRun() {
    for (int i = 1; i <= 5; i++) {
      summarised("a" + i, "2026-11-2" + i + "T10:00:00Z");
    }
    answers = title -> {
      throw new IllegalStateException("model down");
    };

    sweep(THEMES, 20).sweep();
    // Three failures in a row stop the run: the other two were never asked.
    assertThat(asked).hasSize(3);
    assertThat(theme("a5").attempts()).isEqualTo(1);
    assertThat(theme("a5").themes()).isEmpty();

    sweep(THEMES, 20).sweep();
    sweep(THEMES, 20).sweep();
    asked.clear();
    sweep(THEMES, 20).sweep();
    // a5..a3 have failed three times and are left alone; a2 and a1 are still being tried.
    assertThat(asked).containsExactly("Title a2|Summary of a2", "Title a1|Summary of a1");
    assertThat(theme("a5").attempts()).isEqualTo(3);
  }

  @Test
  void summaryWhoseArticleWasPrunedCostsNothing() {
    summary("orphan-s", "gone", "2026-11-27T10:00:00Z", "Summary of a pruned article");

    assertThat(sweep(THEMES, 20).sweep()).isZero();
    assertThat(asked).isEmpty();
    assertThat(mongoTemplate.count(new Query(), ArticleTheme.class)).isZero();
  }
}
