package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.PlayServiceTest.TestClock;
import com.simonrowe.brainwave.ReadingService.Answered;
import com.simonrowe.brainwave.ReadingService.Cover;
import com.simonrowe.brainwave.ReadingService.Overview;
import com.simonrowe.brainwave.ReadingService.Report;
import com.simonrowe.brainwave.ReadingService.RoundView;
import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import java.time.DayOfWeek;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

/** The rules of the reading game, against a real database with a clock the test moves. */
class ReadingServiceTest extends AbstractIntegrationTest {

  private static final Player PIP = new Player("s", "family", "pip", "laptop");
  private static final String LION = "the-lion-and-the-mouse";
  private static final String CROW = "the-crow-and-the-jug";

  @Autowired
  private BrainwaveMongo brainwave;

  @Autowired
  private WordBook book;

  private final TestClock clock = new TestClock();
  private MongoTemplate mongo;
  private Points points;
  private StoryShelf shelf;
  private PlayService play;
  private ReadingService reading;

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    StoryBook.seed(mongo, clock.instant());
    mongo.insert(new Child("pip", "family", "Pip", "fox", 3, "x", DayOfWeek.FRIDAY,
        clock.instant()));
    points = new Points(brainwave, clock);
    shelf = new StoryShelf(brainwave);
    play = new PlayService(brainwave, new WordLibrary(brainwave, book, clock), points, clock);
    reading = new ReadingService(brainwave, play, shelf, points, clock);
  }

  private StoryQuestion asked(final RoundView round) {
    return shelf.get(round.story().id()).questions().stream()
        .filter(question -> question.text().equals(round.question().text()))
        .findFirst().orElseThrow();
  }

  private Answered right(final RoundView round) {
    final StoryQuestion question = asked(round);
    return reading.answer(PIP, round.roundId(), round.question().position(),
        round.question().go(), question.ask() == Ask.SENTENCE
            ? String.valueOf(question.evidence().getLast()) : question.answers().getFirst());
  }

  private Answered wrong(final RoundView round) {
    final StoryQuestion question = asked(round);
    final Story story = shelf.get(round.story().id());
    return reading.answer(PIP, round.roundId(), round.question().position(),
        round.question().go(), switch (question.ask()) {
          case CHOICE -> question.choices().stream()
              .filter(choice -> !question.answers().contains(choice)).findFirst().orElseThrow();
          case WORD -> StoryBook.wordsOf(story.sentences()).stream()
              .filter(word -> !word.isEmpty() && !question.answers().contains(word))
              .findFirst().orElseThrow();
          case SENTENCE -> String.valueOf(IntStream.range(0, 99)
              .filter(sentence -> !question.evidence().contains(sentence)).findFirst()
              .orElseThrow());
        });
  }

  private Answered readAllRight(final String story) {
    Answered last = right(reading.start(PIP, story));
    while (last.next().question() != null) {
      last = right(last.next());
    }
    return last;
  }

  @Test
  void nothingIsOfferedUntilGrownUpHasReadIt() {
    assertThat(reading.overview(PIP).next()).isNull();
    assertThatThrownBy(() -> reading.start(PIP, null)).hasMessageContaining("409");
    assertThatThrownBy(() -> reading.start(PIP, LION)).hasMessageContaining("404");
    assertThat(play.home(PIP).playNext()).doesNotContain(PlayService.Subject.READING);

    shelf.decide(CROW, Status.APPROVED);
    final Overview page = reading.overview(PIP);
    assertThat(page.next().id()).isEqualTo(CROW);
    assertThat(page.fresh()).hasSize(1);
    assertThat(play.home(PIP).playNext()).contains(PlayService.Subject.READING);
    assertThatThrownBy(() -> reading.start(PIP, LION)).as("still not approved")
        .hasMessageContaining("404");
  }

  @Test
  void questionNeverGivesAwayItsAnswerUntilItIsOver() {
    shelf.decide(LION, Status.APPROVED);
    final RoundView round = reading.start(PIP, null);
    assertThat(round.question().hint()).isNull();
    assertThat(round.question().look()).isEmpty();

    final Answered first = wrong(round);
    assertThat(first.right()).isFalse();
    assertThat(first.again()).isTrue();
    assertThat(first.answer()).isNull();
    assertThat(first.next().question().hint()).isNotBlank();
    assertThat(first.next().question().look()).isNotEmpty();

    final Answered second = right(first.next());
    assertThat(second.points()).as("half as much as first go").isEqualTo(10);
    assertThat(second.answer().because()).isNotBlank();
    assertThat(second.answer().evidence()).isNotEmpty();
    assertThat(second.next().question().position()).isEqualTo(1);
  }

  @Test
  void sameAnswerSentTwicePaysOnce() {
    shelf.decide(LION, Status.APPROVED);
    final RoundView round = reading.start(PIP, null);
    right(round);
    final Answered again = right(round);

    assertThat(again.right()).isTrue();
    assertThat(points.today("pip")).isEqualTo(20);
    assertThat(reading.current(PIP).question().position()).isEqualTo(1);
    assertThatThrownBy(() -> reading.answer(PIP, round.roundId(), 3, 1, "x"))
        .as("skipping ahead").hasMessageContaining("409");
    reading.start(PIP, null);
    assertThatThrownBy(() -> right(round)).as("a reading replaced in another tab")
        .hasMessageContaining("409");
  }

  @Test
  void slipOfTheKeyboardIsNotWrong() {
    shelf.decide(LION, Status.APPROVED);
    RoundView round = reading.start(PIP, null);
    while (round.question() == null || round.question().ask() != Ask.WORD) {
      round = round.question() == null ? reading.start(PIP, null) : right(round).next();
    }
    final int position = round.question().position();
    for (final String slip : List.of("zzqx", "two words", "")) {
      final Answered answered = reading.answer(PIP, round.roundId(), position, 1, slip);
      assertThat(answered.note()).isNotBlank();
      assertThat(answered.right()).isNull();
      assertThat(answered.next().question().go()).isEqualTo(1);
    }
    final String word = asked(round).answers().getFirst();
    assertThat(reading.answer(PIP, round.roundId(), position, 1,
        "“" + word.toUpperCase(Locale.UK) + ".”").right()).isTrue();
  }

  @Test
  void eachReadingAsksNewQuestionsAndFinishingThemAllPaysOnce() {
    shelf.decide(LION, Status.APPROVED);
    assertThat(readAllRight(LION).finished()).isFalse();
    assertThat(readAllRight(LION).finished()).isFalse();
    clock.add(Duration.ofDays(1));
    assertThat(readAllRight(LION).finished()).isTrue();
    assertThat(points.today("pip")).isEqualTo(4 * 20 + Points.SHINY);

    final Overview page = reading.overview(PIP);
    assertThat(page.finished()).isEqualTo(1);
    assertThat(page.read()).extracting(Cover::got).containsExactly(12);
    assertThat(readAllRight(LION).finished()).as("only once").isFalse();
  }

  @Test
  void marksShowEveryQuestionWithItsReason() {
    shelf.decide(LION, Status.APPROVED);
    RoundView round = reading.start(PIP, null);
    round = wrong(round).next();
    round = reading.answer(PIP, round.roundId(), 0, 2, null).next();
    while (round.question() != null) {
      round = right(round).next();
    }

    assertThat(round.marks()).hasSize(4);
    assertThat(round.marks().getFirst().right()).isFalse();
    assertThat(round.marks()).allSatisfy(mark ->
        assertThat(mark.answer().because()).isNotBlank());
    assertThat(round.points()).isEqualTo(60);
  }

  @Test
  void grownUpSeesMistakesAndWhetherTheyHaveBeenPutRight() {
    shelf.decide(LION, Status.APPROVED);
    final Child pip = mongo.findById("pip", Child.class);
    final String missed = reading.start(PIP, null).question().text();
    RoundView round = wrong(reading.current(PIP)).next();
    while (round.question() != null) {
      round = right(round).next();
    }
    final Report report = reading.report(pip, "2027-01-01");
    assertThat(report.read()).isEqualTo(1);
    assertThat(report.weeksLeft()).isZero();
    assertThat(report.mistakes()).singleElement().satisfies(mistake -> {
      assertThat(mistake.question()).isEqualTo(missed);
      assertThat(mistake.rightSince()).isFalse();
    });
    assertThat(report.skills().stream().mapToInt(ReadingService.SkillView::asked).sum())
        .isEqualTo(4);

    clock.add(Duration.ofDays(1));
    for (int again = 0; again < 3; again++) {
      readAllRight(LION);
    }
    assertThat(reading.report(pip, "2027-01-01").mistakes()).singleElement()
        .satisfies(mistake -> assertThat(mistake.rightSince()).isTrue());
    assertThat(reading.report(pip, "2027-01-12").mistakes()).as("older than asked for")
        .isEmpty();
  }

  @Test
  void seedingAgainNeverChangesWhatGrownUpDecided() {
    shelf.decide(LION, Status.LEFT_OUT);
    shelf.leaveOut(CROW, 3, true);
    StoryBook.seed(mongo, clock.instant());

    assertThat(shelf.get(LION).status()).isEqualTo(Status.LEFT_OUT);
    assertThat(shelf.get(CROW).asked()).hasSize(11).noneMatch(each -> each.number() == 3);
    assertThat(shelf.all(List.of())).as("the years take turns").hasSize(40)
        .extracting(Story::band).startsWith("5-6", "3-4", "5-6", "3-4");
    for (int number = 4; number < 11; number++) {
      shelf.leaveOut(CROW, number, true);
    }
    assertThatThrownBy(() -> shelf.leaveOut(CROW, 11, true)).as("too few left to ask")
        .hasMessageContaining("400");
    assertThatThrownBy(() -> shelf.leaveOut(CROW, 99, true)).hasMessageContaining("404");
  }
}
