package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.LearningReports.Detail;
import com.simonrowe.brainwave.LearningReports.Known;
import com.simonrowe.brainwave.LearningReports.Missed;
import com.simonrowe.brainwave.LearningReports.Week;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/** What CoParent is told about a child's week. */
class LearningReportsTest extends AbstractIntegrationTest {

  /** Monday the week before last week's Sunday is 4 January 2027. */
  private static final LocalDate MONDAY = LocalDate.parse("2027-01-04");
  private static final String ROBIN = "coparent-robin";

  @Autowired
  private BrainwaveMongo database;
  @Autowired
  private BrainwaveProperties properties;
  @Autowired
  private BrainwaveFamilyService families;
  @Autowired
  private WordLibrary words;
  @Autowired
  private WordBook book;
  @Autowired
  private MathsGame maths;
  @Autowired
  private GrammarGame grammar;
  @Autowired
  private StoryShelf shelf;
  @Autowired
  private PaperService papers;
  @Autowired
  private Praises praises;
  @Autowired
  private GrownUps grownUps;

  private MongoTemplate mongo;
  private String pip;

  @BeforeEach
  void onePlayerLinkedToRobin() {
    mongo = database.template();
    pip = BrainwaveTestData.linkedChild(mongo, ROBIN);
  }

  private LearningReports on(final LocalDate day) {
    return new LearningReports(database, properties, families, words, maths, grammar, shelf,
        papers, praises, grownUps, Clock.fixed(day.atTime(12, 0).toInstant(ZoneOffset.UTC),
            ZoneOffset.UTC));
  }

  private Week week(final LocalDate day) {
    return on(day).weeks(List.of(ROBIN, "somebody else")).get(ROBIN);
  }

  private void spelt(final String word, final boolean right, final LocalDate day) {
    mongo.insert(new Attempt(UUID.randomUUID().toString(), "family", pip, "r", 0, 1,
        Round.Kind.PRACTICE, word, "o", "typed", right, 0, day.toString(), Instant.EPOCH));
  }

  private void answered(final Course course, final String skill, final boolean right,
      final LocalDate day) {
    mongo.insert(new SkillAttempt(UUID.randomUUID().toString(), "family", pip, "r", 0, 1,
        Round.Kind.PRACTICE, skill, "What is {3/4} of 8?", "6", right ? "6" : "{1/2}", right, 0,
        day.toString(), Instant.EPOCH), course.attempts());
  }

  @Test
  void saysWhatTheyDidWhatIsGoingWellAndWhatIsNot() {
    spelt("known already", true, MONDAY.minusDays(3));
    spelt("known already", true, MONDAY);
    spelt("new", true, MONDAY);
    spelt("missed", false, MONDAY);
    for (int answer = 0; answer < 4; answer++) {
      answered(Course.MATHS, "y3-add", true, MONDAY.plusDays(2));
      answered(Course.GRAMMAR, "g3-verbs", answer == 0, MONDAY.plusDays(2));
    }
    // Two answers are too few to call a skill tricky.
    answered(Course.GRAMMAR, "g3-nouns", false, MONDAY.plusDays(2));
    answered(Course.GRAMMAR, "g3-nouns", false, MONDAY.plusDays(2));
    mongo.insert(new Paper("p", "family", pip, Paper.Kind.ARITHMETIC, false, List.of(),
        Instant.EPOCH, Instant.EPOCH, Instant.EPOCH, 0, 0, MONDAY.toString()));

    final Week week = week(MONDAY.plusDays(3));

    assertThat(week.nickname()).isEqualTo("Pip");
    assertThat(week.days())
        .containsExactly(true, false, true, false, false, false, false);
    assertThat(week.lines()).containsExactly(
        "13 questions, 7 right first time. Knows **1 more spelling** than last week.",
        "Going well: **%s**. Finding tricky: **Verbs**. 1 SATs practice paper: 0 out of 0."
            .formatted(com.simonrowe.brainwave.skills.Skills.named("y3-add").name()));
  }

  @Test
  void quietWeekSaysWhenTheyLastPlayed() {
    assertThat(week(MONDAY).lines()).containsExactly("Hasn’t played yet.");
    answered(Course.MATHS, "y3-add", true, MONDAY.minusDays(9));
    spelt("word", true, MONDAY.minusDays(4));

    final Week week = week(MONDAY);

    assertThat(week.played()).isFalse();
    assertThat(week.lines()).containsExactly(
        "Hasn’t played yet this week. Last played on Thursday 31 December.");
  }

  /** Pip's words are due on Fridays. */
  @Test
  void asksForSchoolWordsFromTheDayBeforeUntilTheyAreInOrItIsTooLate() {
    final LocalDate friday = MONDAY.plusDays(4);
    assertThat(week(friday.minusDays(2)).wordsDue()).isNull();
    for (final LocalDate day : List.of(friday.minusDays(1), friday, friday.plusDays(2))) {
      assertThat(week(day).wordsDue()).as("on %s", day).isEqualTo(friday);
    }
    assertThat(week(friday.plusDays(3)).wordsDue()).isNull();
    assertThat(week(friday.plusDays(2)).wordsNext()).isEqualTo(friday.plusDays(7));

    mongo.save(new org.bson.Document(Map.of("_id", "set", "childId", pip, "addedOn",
        friday.minusDays(1).toString())), WordSet.COLLECTION);
    assertThat(week(friday).wordsDue()).isNull();
  }

  @Test
  void detailCountsWhatTheyKnowAndListsWhatIsStillWrong() {
    WordLibrary.seed(mongo, book, Instant.now());
    final LocalDate today = LocalDate.now(SchoolDay.LONDON);
    answered(Course.MATHS, "y3-add", false, today);
    answered(Course.MATHS, "y3-add", false, today);
    StoryBook.seed(mongo, Instant.now());
    mongo.updateMulti(new Query(), Update.update("status", Story.Status.APPROVED), Story.class);
    mongo.insert(new ReadingAttempt("read", "family", pip, "r", 0, 1,
        mongo.findOne(new Query(), Story.class).id(), "A story", 0, StoryQuestion.Type.FIND, "Who?",
        "Sam", "Sam", true, 0, today.toString(), Instant.now()));

    final Detail detail = on(today).detail(ROBIN).orElseThrow();

    assertThat(detail.known()).extracting(Known::subject)
        .containsExactly("Spelling", "Maths", "Grammar", "Reading");
    assertThat(detail.known().get(1).total()).isGreaterThan(20);
    assertThat(detail.known().getLast().got()).isEqualTo(1);
    assertThat(detail.known().getLast().total()).isGreaterThan(1);
    assertThat(detail.missed())
        .containsExactly(new Missed("What is 3/4 of 8?", "1/2", "6"));
    assertThat(on(today).detail("somebody else")).isEmpty();
  }

  @Test
  void copyMadeByTryingTheGameIsNotAnotherLinkedChild() {
    new Trials(database, org.mockito.Mockito.mock(PlaySessions.class), Clock.systemUTC())
        .start(families.child("family", pip), "owner");

    assertThat(on(MONDAY).linked()).containsExactly(ROBIN);
    assertThat(on(MONDAY).weeks(List.of(ROBIN))).hasSize(1);
  }

  @Test
  void pagesAreOfferedOnlyToSomebodyWhoCanOpenThem() {
    mongo.insert(new Helper("h", "family", "bob@example.com", "Bob", Instant.EPOCH, null, null));
    final List<String> robin = List.of(ROBIN);
    assertThat(on(MONDAY).pagesFor(robin, "auth0|alice", null)).isPresent();
    assertThat(on(MONDAY).pagesFor(robin, "auth0|bob", "Bob@example.com")).isPresent();
    assertThat(on(MONDAY).pagesFor(robin, "auth0|sam", "sam@example.com")).isEmpty();
    assertThat(on(MONDAY).pagesFor(List.of("other"), "auth0|alice", null)).isEmpty();
  }
}
