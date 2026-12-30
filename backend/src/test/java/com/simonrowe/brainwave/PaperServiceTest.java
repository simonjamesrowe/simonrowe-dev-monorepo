package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.Paper.Asked;
import com.simonrowe.brainwave.Paper.Kind;
import com.simonrowe.brainwave.PaperService.PaperView;
import com.simonrowe.brainwave.PlayServiceTest.TestClock;
import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.SkillQuestion;
import com.simonrowe.brainwave.skills.Skills;
import java.time.DayOfWeek;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/** The rules of the timed papers, against a real database with a clock the test moves. */
class PaperServiceTest extends AbstractIntegrationTest {

  private static final Player PIP = new Player("s", "family", "pip", "laptop");
  private static final Player ZIGGY = new Player("s2", "family", "ziggy", "laptop");

  @Autowired
  private BrainwaveMongo brainwave;

  @Autowired
  private WordBook book;

  private final TestClock clock = new TestClock();
  private MongoTemplate mongo;
  private Points points;
  private GrammarGame grammar;
  private PaperService papers;

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    StoryBook.seed(mongo, clock.instant());
    mongo.insert(new Child("pip", "family", "Pip", "fox", 3, "x", DayOfWeek.FRIDAY,
        clock.instant(), null, null));
    mongo.insert(new Child("ziggy", "family", "Ziggy", "owl", 6, "x", DayOfWeek.MONDAY,
        clock.instant(), null, null));
    points = new Points(brainwave, clock);
    final PlayService play =
        new PlayService(brainwave, new WordLibrary(brainwave, book, clock), points, clock);
    final StoryShelf shelf = new StoryShelf(brainwave);
    grammar = new GrammarGame(brainwave, play, points, clock);
    papers = new PaperService(brainwave, play, new MathsGame(brainwave, play, points, clock),
        grammar, new ReadingService(brainwave, play, shelf, points, clock), shelf, clock);
  }

  private void approveStories() {
    mongo.updateMulti(new Query(), new Update().set("status", Status.APPROVED), Story.class);
  }

  private static String rightAnswer(final Asked asked) {
    if (asked.item() == null) {
      return asked.question().ask() == StoryQuestion.Ask.SENTENCE
          ? String.valueOf(asked.question().evidence().getFirst())
          : asked.question().answers().getFirst();
    }
    final SkillQuestion question = asked.item().question();
    return switch (question.ask()) {
      case PICK -> question.spots().stream().map(String::valueOf)
          .collect(Collectors.joining(","));
      case CHOICE -> question.answer();
      default -> question.answer().replace("{", "").replace("}", "");
    };
  }

  private void answerAll(final PaperView paper) {
    final List<Asked> asked = mongo.findById(paper.id(), Paper.class).asked();
    for (int position = 0; position < asked.size(); position++) {
      papers.answer(ZIGGY, paper.id(), position, rightAnswer(asked.get(position)));
    }
  }

  @Test
  void everyPaperCanBeAnsweredInFullAndIsAsLongAsItSays() {
    approveStories();
    for (final Kind kind : Kind.values()) {
      for (final boolean full : List.of(true, false)) {
        final PaperView paper = papers.start(ZIGGY, kind, full);
        assertThat(paper.questions()).as(kind.title()).hasSize(kind.questions(full));
        assertThat(paper.secondsLeft()).isEqualTo(kind.minutes(full) * 60L);
        answerAll(paper);
        final PaperView marked = papers.finish(ZIGGY, paper.id());
        assertThat(marked.right()).as(kind.title()).isEqualTo(kind.questions(full));
        assertThat(marked.questions()).isEmpty();
        assertThat(marked.marks()).hasSize(kind.questions(full))
            .allMatch(PaperService.Marked::right);
      }
    }
    assertThat(papers.overview(ZIGGY).results()).hasSize(8)
        .allMatch(result -> result.right() == result.total());
    assertThat(points.today("ziggy")).as("papers keep to the daily limit")
        .isEqualTo(Points.DAILY_LIMIT);
  }

  @Test
  void paperUsesEverySkillBeforeAnyTwice() {
    final PaperView paper = papers.start(ZIGGY, Kind.GRAMMAR, true);
    assertThat(mongo.findById(paper.id(), Paper.class).asked().stream()
        .map(asked -> asked.item().skill()).distinct())
        .hasSameSizeAs(Skills.grammar(6)).hasSizeGreaterThan(20);
    assertThat(paper.questions()).extracting(asked -> asked.skill().text()
        + asked.skill().passage() + asked.skill().choices()).doesNotHaveDuplicates();
  }

  @Test
  void answersCanBeChangedAndTakenBackAndNothingIsSaidUntilTheEnd() {
    final PaperView paper = papers.start(ZIGGY, Kind.ARITHMETIC, false);
    papers.answer(ZIGGY, paper.id(), 3, "1");
    papers.answer(ZIGGY, paper.id(), 3, "2");
    papers.answer(ZIGGY, paper.id(), 4, "5");
    papers.answer(ZIGGY, paper.id(), 4, " ");

    final PaperView sitting = papers.current(ZIGGY);
    assertThat(sitting.marks()).isEmpty();
    assertThat(sitting.questions().get(3).typed()).isEqualTo("2");
    assertThat(sitting.questions().get(4).typed()).isNull();
    assertThatThrownBy(() -> papers.past(ZIGGY, paper.id())).as("while it is being sat")
        .hasMessageContaining("404");
    assertThatThrownBy(() -> papers.answer(ZIGGY, paper.id(), 12, "1"))
        .hasMessageContaining("409");
    assertThatThrownBy(() -> papers.answer(ZIGGY, paper.id(), 0, "9".repeat(401)))
        .hasMessageContaining("400");
    assertThat(points.today("ziggy")).isZero();
  }

  @Test
  void timeRunsOutWhetherOrNotAnybodyIsThere() {
    final PaperView paper = papers.start(ZIGGY, Kind.ARITHMETIC, false);
    final List<Asked> asked = mongo.findById(paper.id(), Paper.class).asked();
    papers.answer(ZIGGY, paper.id(), 0, rightAnswer(asked.getFirst()));
    clock.add(Duration.ofMinutes(10).plusSeconds(5));
    papers.answer(ZIGGY, paper.id(), 1, rightAnswer(asked.get(1)));
    clock.add(Duration.ofSeconds(6));

    assertThatThrownBy(() -> papers.answer(ZIGGY, paper.id(), 2, "1"))
        .hasMessageContaining("Time’s up");
    assertThat(papers.overview(ZIGGY).sitting()).isNull();
    final PaperView marked = papers.current(ZIGGY);
    assertThat(marked.right()).as("with one that was already on its way").isEqualTo(2);
    assertThat(papers.current(ZIGGY)).isNull();
    assertThat(papers.finish(ZIGGY, paper.id()).right()).as("handed in again").isEqualTo(2);
  }

  @Test
  void whatWentWrongOnPaperCountsInPractice() {
    final PaperView paper = papers.start(ZIGGY, Kind.GRAMMAR, false);
    papers.answer(ZIGGY, paper.id(), 0, "");
    papers.finish(ZIGGY, paper.id());

    assertThat(grammar.report(mongo.findById("ziggy", Child.class), "2027-01-01").firstGoes())
        .hasSize(15).noneMatch(SkillAttempt::right);
    final long met = grammar.overview(ZIGGY).strands().stream()
        .flatMap(strand -> strand.skills().stream()).filter(SkillGame.SkillView::started).count();
    assertThat(met).isEqualTo(15);
  }

  @Test
  void startingAnotherMarksOneThatWasBegunAndForgetsOneThatWasNot() {
    papers.start(ZIGGY, Kind.ARITHMETIC, false);
    final PaperView begun = papers.start(ZIGGY, Kind.REASONING, false);
    papers.answer(ZIGGY, begun.id(), 0, "1");
    papers.start(ZIGGY, Kind.GRAMMAR, false);

    assertThat(papers.overview(ZIGGY).results()).extracting(PaperService.Result::id)
        .containsExactly(begun.id());
    assertThat(papers.overview(ZIGGY).sitting()).isEqualTo("Grammar and punctuation");
  }

  @Test
  void readingPaperWaitsForStoriesAndAsksAboutOnesNotReadLately() {
    assertThatThrownBy(() -> papers.start(ZIGGY, Kind.READING, true))
        .hasMessageContaining("still being checked");
    approveStories();
    final PaperView first = papers.start(ZIGGY, Kind.READING, true);
    assertThat(first.stories()).hasSize(3);
    assertThat(first.questions()).allMatch(question -> question.storyId() != null);
    papers.answer(ZIGGY, first.id(), 0, "x");
    papers.finish(ZIGGY, first.id());

    final List<String> read = first.stories().stream().map(ReadingService.Text::id).toList();
    assertThat(papers.start(ZIGGY, Kind.READING, true).stories())
        .extracting(ReadingService.Text::id).doesNotContainAnyElementsOf(read);
  }

  @Test
  void onlyYearSixSitThem() {
    assertThatThrownBy(() -> papers.overview(PIP)).hasMessageContaining("404");
    assertThatThrownBy(() -> papers.start(PIP, Kind.GRAMMAR, false))
        .hasMessageContaining("404");
    final PaperView paper = papers.start(ZIGGY, Kind.GRAMMAR, false);
    papers.finish(ZIGGY, paper.id());
    final Player other = new Player("s3", "family", "other", "laptop");
    assertThatThrownBy(() -> papers.past(other, paper.id())).hasMessageContaining("404");
    assertThat(Skills.maths(6).stream().filter(Skill::tested)).hasSizeGreaterThan(10);
  }
}
