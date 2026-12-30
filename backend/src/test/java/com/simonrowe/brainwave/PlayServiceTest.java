package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.PlayService.Answered;
import com.simonrowe.brainwave.PlayService.RoundView;
import com.simonrowe.brainwave.Round.Kind;
import com.simonrowe.brainwave.RoundPlanner.Focus;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.Word.Clip;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.web.server.ResponseStatusException;

/** The rules of the game, played against a real database with a clock the test moves. */
class PlayServiceTest extends AbstractIntegrationTest {

  private static final Player PIP = new Player("s", "family", "pip", "laptop");
  private static final Player ZIGGY = new Player("s2", "family", "ziggy", "laptop");

  @Autowired
  private BrainwaveMongo brainwave;

  @Autowired
  private WordBook book;

  private final TestClock clock = new TestClock();
  private MongoTemplate mongo;
  private WordLibrary words;
  private PlayService play;

  /** A clock that only moves when told to. */
  static final class TestClock extends Clock {
    private Instant now = Instant.parse("2027-01-11T16:00:00Z");

    void add(final Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final ZoneId zone) {
      return Clock.fixed(now, zone);
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    WordLibrary.seed(mongo, book, clock.instant());
    mongo.updateMulti(new Query(),
        new Update().set("clip", new Clip("c.mp3", 1, 2, clock.instant())), Word.class);
    mongo.insert(new Child("pip", "family", "Pip", "fox", 3, "x", DayOfWeek.FRIDAY,
        clock.instant(), null, null));
    mongo.insert(new Child("ziggy", "family", "Ziggy", "owl", 6, "x", DayOfWeek.MONDAY,
        clock.instant(), null, null));
    words = new WordLibrary(brainwave, book, clock);
    play = new PlayService(brainwave, words, new Points(brainwave, clock), clock);
  }

  private String wordAt(final Player player, final int position) {
    return mongo.findById(player.childId(), Round.class).items().get(position).wordId();
  }

  private Answered right(final Player player, final RoundView round, final int position) {
    return play.answer(player, round.roundId(), position, 1, wordAt(player, position));
  }

  private int points(final Player player) {
    return play.home(player).week();
  }

  @Test
  void sameAnswerSentTwicePaysOnceAndReturnsTheSameResult() {
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    final Answered first = right(PIP, round, 0);
    final Answered again = play.answer(PIP, round.roundId(), 0, 1, "something else");

    assertThat(first.points()).isEqualTo(10);
    assertThat(again.right()).isTrue();
    assertThat(points(PIP)).isEqualTo(10);
    assertThat(play.current(PIP).question().position()).isEqualTo(1);
    assertThat(mongo.count(new Query(), Attempt.class)).isEqualTo(1);
  }

  @Test
  void answerCutOffPartWayIsFinishedWhenSentAgain() {
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    final String word = wordAt(PIP, 0);
    // As left by a crash straight after the answer was stored: no points, sticker or next word.
    mongo.insert(new Attempt(Attempt.id(round.roundId(), 0, 1), "family", "pip",
        round.roundId(), 0, 1, Kind.PRACTICE, word, "o", word, true, 10, "2027-01-11",
        clock.instant()));

    right(PIP, round, 0);

    assertThat(points(PIP)).isEqualTo(10);
    assertThat(mongo.findById(Sticker.id("pip", word), Sticker.class).state())
        .isEqualTo(State.GOT);
    assertThat(play.current(PIP).question().position()).isEqualTo(1);
  }

  @Test
  void onlyTheWordBeingAskedCanBeAnswered() {
    final RoundView old = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);

    assertThatThrownBy(() -> right(PIP, old, 0)).as("a round replaced in another tab")
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    assertThatThrownBy(() -> right(PIP, round, 3)).as("skipping ahead")
        .hasMessageContaining("409");
    assertThatThrownBy(() -> play.answer(PIP, round.roundId(), 0, 2, wordAt(PIP, 0)))
        .as("a second look before a first go").hasMessageContaining("409");
    assertThat(points(PIP)).isZero();
  }

  @Test
  void pointsStopAtTheDailyLimitButPlayingDoesNot() {
    for (int rounds = 0; rounds < 3; rounds++) {
      final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
      for (int position = 0; position < round.total(); position++) {
        assertThat(right(PIP, round, position).right()).isTrue();
      }
    }
    assertThat(points(PIP)).isEqualTo(Points.DAILY_LIMIT);

    clock.add(Duration.ofDays(1));
    right(PIP, play.start(PIP, Kind.PRACTICE, Focus.NEXT, null), 0);
    assertThat(points(PIP)).isEqualTo(Points.DAILY_LIMIT + 10);
  }

  @Test
  void wordStillKnownTwoWeeksLaterTurnsShinyOnce() {
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    final String word = wordAt(PIP, 0);
    right(PIP, round, 0);
    clock.add(Duration.ofDays(14));

    final RoundView later = play.start(PIP, Kind.PRACTICE, Focus.AGAIN, null);
    assertThat(wordAt(PIP, 0)).isEqualTo(word);
    final Answered shiny = right(PIP, later, 0);

    assertThat(shiny.shiny()).isTrue();
    assertThat(points(PIP)).isEqualTo(Points.FIRST_GO + Points.SHINY);
    right(PIP, later, 0);
    assertThat(points(PIP)).as("sent twice").isEqualTo(Points.FIRST_GO + Points.SHINY);
  }

  @Test
  void testSaysNothingUntilTheEnd() {
    final RoundView test = play.start(ZIGGY, Kind.TEST, Focus.NEXT, null);
    assertThat(test.total()).isEqualTo(20);
    assertThat(test.question().why()).isNull();

    Answered last = null;
    for (int position = 0; position < 20; position++) {
      last = position == 4 ? play.answer(ZIGGY, test.roundId(), position, 1, "wrongg")
          : right(ZIGGY, test, position);
      assertThat(last.right()).isNull();
      assertThat(last.text()).isNull();
      assertThat(last.points()).isZero();
    }
    assertThat(last.next().question()).isNull();
    assertThat(last.next().marks()).hasSize(20)
        .filteredOn(mark -> !mark.right()).singleElement()
        .satisfies(mark -> assertThat(mark.typed()).isEqualTo("wrongg"));
  }

  @Test
  void year6WorksThroughBothListsAndYear3OnlyTheirOwn() {
    assertThat(words.known(mongo.findById("ziggy", Child.class)).statutory()).hasSize(213)
        .startsWith("accommodate").endsWith("women");
    assertThat(words.known(mongo.findById("pip", Child.class)).statutory()).hasSize(109);
  }

  @Test
  void reportedRecordingIsSkippedThenShownInstead() {
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    final String word = wordAt(PIP, 0);

    assertThat(play.soundedWrong(PIP, round.roundId(), 0).question().position()).isEqualTo(1);
    assertThat(points(PIP)).isZero();
    assertThat(words.toHear("family")).extracting(Word::id).contains(word);

    play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    assertThat(wordAt(PIP, 0)).isEqualTo(word);
    assertThat(play.current(PIP).question().clip()).isNull();
    assertThat(play.current(PIP).question().show()).isEqualTo(word);
  }

  @Test
  void leagueRestartsOnMondayAndRemembersWhoWon() {
    right(PIP, play.start(PIP, Kind.PRACTICE, Focus.NEXT, null), 0);
    clock.add(Duration.ofDays(7));
    right(ZIGGY, play.start(ZIGGY, Kind.PRACTICE, Focus.NEXT, null), 0);

    final PlayService.Home home = play.home(ZIGGY);
    assertThat(home.league()).extracting(Points.LeagueRow::nickname)
        .containsExactly("Ziggy", "Pip");
    assertThat(home.league()).extracting(Points.LeagueRow::points).containsExactly(10, 0);
    assertThat(home.winners()).containsExactly(
        new Points.Winner("2027-01-11", List.of("Pip"), List.of("fox"), 10));
  }

  @Test
  void schoolWordsLastOneWeekAndTodaysMistakeCanBeReplaced() {
    final Child pip = mongo.findById("pip", Child.class);
    words.addSet(pip, List.of("wrong"));
    words.addSet(pip, List.of("knight", "eight"));
    assertThat(words.currentSet("pip").orElseThrow().words()).containsExactly("knight", "eight");
    assertThat(mongo.findById("eight", Word.class).source()).isEqualTo(Word.Source.STATUTORY);

    clock.add(Duration.ofDays(8));
    assertThat(words.currentSet("pip")).isEmpty();
    assertThat(play.start(PIP, Kind.PRACTICE, Focus.SCHOOL, null).total()).isEqualTo(8);
  }

  @Test
  void practisingOneSpellingPatternAsksOnlyItsWordsAndLetsTheTopicGo() {
    final Child pip = mongo.findById("pip", Child.class);
    mongo.updateFirst(WordLibrary.byId("pip"), new Update().set("topic",
        new Child.Topic(Subject.SPELLING, "list-3-4", "The list")), Child.class);
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, "list-3-4");
    for (int position = 0; position < round.total(); position++) {
      assertThat(mongo.findById("pip", Child.class).topic()).isNotNull();
      assertThat(words.known(pip).statutory()).contains(wordAt(PIP, position));
      right(PIP, round, position);
    }
    assertThat(play.home(PIP).topic()).isNull();
  }

  @Test
  void afterTheFinishingTimeNothingNewStartsUntilTheMorning() {
    final RoundView round = play.start(PIP, Kind.PRACTICE, Focus.NEXT, null);
    // The clock starts at ten in the morning.
    mongo.updateFirst(WordLibrary.byId("pip"), new Update().set("stopsAt", "19:30"),
        Child.class);
    assertThat(play.home(PIP).closed()).isFalse();
    clock.add(Duration.ofHours(10));

    assertThat(play.home(PIP).closed()).isTrue();
    assertThatThrownBy(() -> play.start(PIP, Kind.PRACTICE, Focus.NEXT, null))
        .hasMessageContaining("That’s it for today");
    assertThat(right(PIP, round, 0).points()).as("a round begun before can be finished")
        .isEqualTo(10);
    assertThat(play.home(ZIGGY).closed()).isFalse();

    clock.add(Duration.ofHours(10));
    assertThat(play.home(PIP).closed()).as("six in the morning").isFalse();
  }
}
