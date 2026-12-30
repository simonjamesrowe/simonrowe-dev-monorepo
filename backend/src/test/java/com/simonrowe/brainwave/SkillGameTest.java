package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.SkillRound.Item;
import com.simonrowe.brainwave.SkillGame.Answered;
import com.simonrowe.brainwave.SkillGame.RoundView;
import com.simonrowe.brainwave.PlayServiceTest.TestClock;
import com.simonrowe.brainwave.Round.Kind;
import com.simonrowe.brainwave.Sticker.State;
import java.time.DayOfWeek;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** The rules of the maths game, against a real database with a clock the test moves. */
class SkillGameTest extends AbstractIntegrationTest {

  private static final Player PIP = new Player("s", "family", "pip", "laptop");
  private static final Player ZIGGY = new Player("s2", "family", "ziggy", "laptop");
  private static final String HEAD = "y3-count";
  private static final String NOTEPAD = "y3-add";

  @Autowired
  private BrainwaveMongo brainwave;

  @Autowired
  private WordBook book;

  private final TestClock clock = new TestClock();
  private MongoTemplate mongo;
  private Points points;
  private SkillGame maths;

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    mongo.insert(new Child("pip", "family", "Pip", "fox", 3, "x", DayOfWeek.FRIDAY,
        clock.instant(), null, null));
    mongo.insert(new Child("ziggy", "family", "Ziggy", "owl", 6, "x", DayOfWeek.MONDAY,
        clock.instant(), null, null));
    points = new Points(brainwave, clock);
    maths = new MathsGame(brainwave,
        new PlayService(brainwave, new WordLibrary(brainwave, book, clock), points, clock),
        points, clock);
  }

  private Answered right(final Player player, final RoundView round, final int position) {
    return maths.answer(player, round.roundId(), position, 1, answerTo(player, position));
  }

  private String answerTo(final Player player, final int position) {
    final Item item = mongo.findById(player.childId(), SkillRound.class, "maths_rounds")
        .items().get(position);
    return item.question().answer().replace("{", "").replace("}", "");
  }

  private void playAllRight(final String skill) {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, skill);
    for (int position = 0; position < round.total(); position++) {
      assertThat(right(PIP, round, position).right()).isTrue();
    }
  }

  private SkillProgress progress(final String skill) {
    return mongo.findById(SkillProgress.id("pip", skill), SkillProgress.class,
        "maths_skills");
  }

  @Test
  void skillIsNewUntilOneQuestionOnItHasBeenAnswered() {
    assertThat(maths.start(PIP, Kind.TEST, null).question().fresh()).as("in a test").isFalse();
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);
    assertThat(round.question().key()).isEqualTo(HEAD);
    assertThat(round.question().fresh()).isTrue();

    assertThat(right(PIP, round, 0).next().question().fresh()).isFalse();
    assertThat(maths.start(PIP, Kind.PRACTICE, HEAD).question().fresh()).isFalse();
  }

  @Test
  void questionForTheNotepadEarnsDouble() {
    right(PIP, maths.start(PIP, Kind.PRACTICE, HEAD), 0);
    assertThat(points.today("pip")).isEqualTo(10);
    right(PIP, maths.start(PIP, Kind.PRACTICE, NOTEPAD), 0);
    assertThat(points.today("pip")).isEqualTo(30);
  }

  @Test
  void sameAnswerSentTwicePaysOnceAndCountsOnce() {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);
    right(PIP, round, 0);
    final Answered again = maths.answer(PIP, round.roundId(), 0, 1, "0");

    assertThat(again.right()).isTrue();
    assertThat(points.today("pip")).isEqualTo(10);
    assertThat(progress(HEAD).recent()).hasSize(1);
    assertThat(maths.current(PIP).question().position()).isEqualTo(1);
  }

  @Test
  void answerCutOffPartWayIsFinishedWhenSentAgain() {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);
    // As left by a crash straight after the answer was stored.
    mongo.insert(new SkillAttempt(Attempt.id(round.roundId(), 0, 1), "family", "pip",
        round.roundId(), 0, 1, Kind.PRACTICE, HEAD, "q", "1", "1", true, 10, "2027-01-11",
        clock.instant()), "maths_attempts");

    right(PIP, round, 0);

    assertThat(points.today("pip")).isEqualTo(10);
    assertThat(progress(HEAD).recent()).hasSize(1);
    assertThat(maths.current(PIP).question().position()).isEqualTo(1);
  }

  @Test
  void onlyTheQuestionBeingAskedCanBeAnswered() {
    final RoundView old = maths.start(PIP, Kind.PRACTICE, HEAD);
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);

    assertThatThrownBy(() -> right(PIP, old, 0)).as("a round replaced in another tab")
        .hasMessageContaining("409");
    assertThatThrownBy(() -> right(PIP, round, 3)).as("skipping ahead")
        .hasMessageContaining("409");
    assertThatThrownBy(() -> maths.answer(PIP, round.roundId(), 0, 2, answerTo(PIP, 0)))
        .as("a second go before a first").hasMessageContaining("409");
    assertThatThrownBy(() -> maths.start(PIP, Kind.PRACTICE, "y6-pie"))
        .as("a skill for another year").hasMessageContaining("404");
    assertThat(points.today("pip")).isZero();
  }

  @Test
  void hintComesAfterOneMissAndTheMethodOnlyAtTheEnd() {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, NOTEPAD);
    assertThat(round.question().hint()).isNull();

    final Answered first = maths.answer(PIP, round.roundId(), 0, 1, "1");
    assertThat(first.right()).isFalse();
    assertThat(first.again()).isTrue();
    assertThat(first.method()).isNull();
    assertThat(first.next().question().hint()).isNotBlank();
    assertThat(first.next().question().position()).isZero();

    final Answered second = maths.answer(PIP, round.roundId(), 0, 2, answerTo(PIP, 0));
    assertThat(second.right()).isTrue();
    assertThat(second.points()).isEqualTo(10);
    assertThat(second.method().layout()).contains("+");
    assertThat(second.next().question().position()).isEqualTo(1);
    assertThat(progress(NOTEPAD).recent()).as("only the first go counts").hasSize(1)
        .noneMatch(SkillProgress.Go::right);
  }

  @Test
  void askingToBeShownEndsTheQuestionAndEarnsNothing() {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, NOTEPAD);
    final Answered shown = maths.answer(PIP, round.roundId(), 0, 1, null);

    assertThat(shown.right()).isFalse();
    assertThat(shown.again()).isFalse();
    assertThat(shown.method().answer()).isNotBlank();
    assertThat(shown.next().question().position()).isEqualTo(1);
    assertThat(points.today("pip")).isZero();
  }

  @Test
  void mistakeWithPictureStillMakesSenseToGrownUpWhoCannotSeeIt() {
    final RoundView round = maths.start(ZIGGY, Kind.PRACTICE, "y6-volume");
    maths.answer(ZIGGY, round.roundId(), 0, 1, null);

    final String yesterday = SchoolDay.today(clock).minusDays(1).toString();
    assertThat(maths.report(mongo.findById("ziggy", Child.class), yesterday).mistakes()
        .getFirst().question()).startsWith(round.question().text())
        .endsWith(round.question().picture().description());
  }

  @Test
  void somethingThatIsNotAnAnswerDoesNotUseUpGo() {
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);
    for (final String typed : List.of("", "lots", "1/", "9".repeat(300))) {
      final Answered note = maths.answer(PIP, round.roundId(), 0, 1, typed);
      assertThat(note.right()).isNull();
      assertThat(note.note()).startsWith("Type a number");
      assertThat(note.next().question().go()).isEqualTo(1);
    }
    assertThatThrownBy(() -> maths.answer(PIP, round.roundId(), 0, 1, "9".repeat(5000)))
        .hasMessageContaining("400");
    final String asFraction = answerTo(PIP, 0) + "/1";
    assertThat(maths.answer(PIP, round.roundId(), 0, 1, asFraction).note())
        .contains("right amount");
    assertThat(mongo.count(new Query(), "maths_attempts")).isZero();
  }

  @Test
  void skillIsGotOnTheSecondDayAndShinyTwoWeeksLater() {
    playAllRight(HEAD);
    assertThat(progress(HEAD).state()).as("one good day could be luck").isEqualTo(State.NEED);

    clock.add(Duration.ofDays(1));
    final RoundView next = maths.start(PIP, Kind.PRACTICE, HEAD);
    assertThat(right(PIP, next, 0).became()).isEqualTo(State.GOT);
    assertThat(right(PIP, next, 1).became()).isNull();
    assertThat(progress(HEAD).dueOn()).isEqualTo("2027-01-26");

    clock.add(Duration.ofDays(14));
    final RoundView later = maths.start(PIP, Kind.PRACTICE, HEAD);
    assertThat(right(PIP, later, 0).became()).isEqualTo(State.SHINY);
    assertThat(points.today("pip")).isEqualTo(Points.FIRST_GO + Points.SHINY);
    right(PIP, later, 0);
    assertThat(points.today("pip")).as("sent twice").isEqualTo(Points.FIRST_GO + Points.SHINY);
  }

  @Test
  void slipBringsSkillBackTomorrowButNeverTakesItAway() {
    playAllRight(HEAD);
    clock.add(Duration.ofDays(1));
    playAllRight(HEAD);
    final RoundView round = maths.start(PIP, Kind.PRACTICE, HEAD);
    maths.answer(PIP, round.roundId(), 0, 1, "1");

    assertThat(progress(HEAD).state()).isEqualTo(State.GOT);
    assertThat(progress(HEAD).dueOn()).isEqualTo("2027-01-13");
  }

  @Test
  void arithmeticTestSaysNothingUntilTheEnd() {
    final RoundView test = maths.start(ZIGGY, Kind.TEST, null);
    assertThat(test.total()).isEqualTo(maths.overview(ZIGGY).testSize()).isGreaterThan(10);

    Answered last = maths.answer(ZIGGY, test.roundId(), 0, 1, "1");
    assertThat(last).isEqualTo(new Answered(null, null, null, 0, null, false, last.next()));
    last = maths.answer(ZIGGY, test.roundId(), 1, 1, null);
    for (int position = 2; position < test.total(); position++) {
      last = right(ZIGGY, test, position);
    }
    assertThat(last.next().question()).isNull();
    assertThat(last.next().marks()).hasSize(test.total())
        .filteredOn(mark -> !mark.right()).hasSize(2)
        .allSatisfy(mark -> assertThat(mark.method().steps()).isNotEmpty());
    assertThat(last.next().points()).isEqualTo(points.today("ziggy")).isPositive();
  }

  @Test
  void spellingAndMathsShareOneDailyLimit() {
    for (int rounds = 0; rounds < 2; rounds++) {
      playAllRight(NOTEPAD);
    }
    assertThat(points.today("pip")).isEqualTo(Points.DAILY_LIMIT);
    assertThat(points.allowed("pip", 10)).isZero();
  }
}
