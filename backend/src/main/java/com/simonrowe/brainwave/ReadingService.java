package com.simonrowe.brainwave;

import com.simonrowe.brainwave.StoryPlanner.Past;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import com.simonrowe.brainwave.StoryQuestion.Type;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Runs the reading game, by the same rules as {@link SkillGame}: an answer sent twice pays
 * once, and neither the answer nor where to find it is sent until the question is over.
 */
@Service
public class ReadingService {

  /** Reading the story comes first, so a question earns double, as one for the notepad does. */
  static final int WORTH = 2;
  private static final int MAX_MISTAKES = 40;
  private static final String WHOLE_STORY = "Think about the whole story, not just one part of it.";
  private static final String LOOK_AGAIN = "Read the part marked in yellow again.";

  private final MongoTemplate mongo;
  private final PlayService play;
  private final StoryShelf shelf;
  private final Points points;
  private final Clock clock;
  private final Random random = new Random();

  public ReadingService(final BrainwaveMongo mongo, final PlayService play,
      final StoryShelf shelf, final Points points, final Clock clock) {
    this.mongo = mongo.template();
    this.play = play;
    this.shelf = shelf;
    this.points = points;
    this.clock = clock;
  }

  /**
   * A story on the shelf.
   *
   * @param got how many of its questions have been answered right first go
   */
  public record Cover(String id, String title, String about, String from, int got,
      int questions) {
  }

  /**
   * The reading page.
   *
   * @param next the story to read next, or null when none has been checked yet
   * @param fresh the new stories left for this week
   * @param read the ones already read, the latest first
   */
  public record Overview(Cover next, List<Cover> fresh, List<Cover> read, int finished) {
  }

  /** The story itself. */
  public record Text(String id, String title, String from, boolean verse,
      List<List<String>> paragraphs) {
  }

  /**
   * The question being asked.
   *
   * @param hint only on a second go
   * @param look the paragraphs to read again, numbered from 0, only on a second go
   */
  public record Question(int position, int go, String skill, Ask ask, String text,
      List<String> choices, String hint, List<Integer> look) {

    static Question first(final int position, final StoryQuestion asked) {
      return new Question(position, 1, asked.type().label(), asked.ask(), asked.text(),
          asked.choices(), null, List.of());
    }
  }

  /** The answer, why, and the sentences that show it. */
  public record Explained(String answer, String because, List<Integer> evidence) {
  }

  /** One finished question. */
  public record Marked(String skill, String text, String typed, boolean right,
      Explained answer) {
  }

  /** One reading: a question while it is going, the marks once it is over. */
  public record RoundView(String roundId, Text story, int total, Question question,
      List<Marked> marks, int points) {
  }

  /**
   * What happened to an answer.
   *
   * @param note why it was not marked, when it did not use up a go
   * @param finished whether this was the last of the story's questions to be got right
   * @param again whether to have a second go at the same question
   */
  public record Answered(Boolean right, String note, Explained answer, int points,
      boolean finished, boolean again, RoundView next) {
  }

  /** How a child does at one kind of question. */
  public record SkillView(String name, int asked, int right) {
  }

  /** A mistake for a grown-up to see. {@code typed} is null when they asked to be shown. */
  public record Mistake(String story, String skill, String question, String typed, String answer,
      String day, boolean rightSince) {
  }

  /** One child's reading for a grown-up. */
  record Report(int read, int finished, int weeksLeft, List<SkillView> skills,
      List<Mistake> mistakes, List<ReadingAttempt> firstGoes) {
  }

  /** An answer put into words, or a note saying why it could not be marked. */
  private record Given(String words, boolean right, String note) {
  }

  Overview overview(final Player player) {
    final Child child = play.child(player);
    final Map<String, Past> past = StoryPlanner.past(shelf.firstGoes(child.id()));
    final List<Story> stories = shelf.forChild(child);
    final LocalDate today = SchoolDay.today(clock);
    final List<Cover> read = stories.stream().filter(story -> past.containsKey(story.id()))
        .sorted(Comparator.<Story, java.time.Instant>comparing(
            story -> past.get(story.id()).lastRead()).reversed())
        .map(story -> cover(story, past)).toList();
    return new Overview(StoryPlanner.next(stories, past, today)
        .map(story -> cover(story, past)).orElse(null),
        StoryPlanner.fresh(stories, past, today).stream().map(story -> cover(story, past))
            .toList(),
        read, (int) read.stream().filter(cover -> cover.got() == cover.questions()).count());
  }

  private static Cover cover(final Story story, final Map<String, Past> past) {
    final Past held = past.get(story.id());
    return new Cover(story.id(), story.title(), story.about(), story.from(),
        held == null ? 0 : (int) story.asked().stream()
            .filter(question -> held.got(question.number())).count(), story.asked().size());
  }

  /** Opens a story: the one chosen, or the one to read next. */
  RoundView start(final Player player, final String storyId) {
    final Child child = play.starting(player);
    final Map<String, Past> past = StoryPlanner.past(shelf.firstGoes(child.id()));
    final List<Story> stories = shelf.forChild(child);
    final LocalDate today = SchoolDay.today(clock);
    final Story chosen;
    if (storyId == null) {
      chosen = StoryPlanner.next(stories, past, today).orElseThrow(() ->
          new ResponseStatusException(HttpStatus.CONFLICT,
              "The stories are still being checked."));
    } else {
      // Only what the page offers: a story already read, or one of this week's new ones.
      chosen = stories.stream().filter(story -> story.id().equals(storyId))
          .filter(story -> past.containsKey(storyId)
              || StoryPlanner.fresh(stories, past, today).contains(story))
          .findFirst().orElseThrow(() ->
              new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such story"));
    }
    final List<StoryQuestion> questions = StoryPlanner
        .questions(chosen, past.get(chosen.id()), today).stream().map(this::mixed).toList();
    return view(mongo.save(new ReadingRound(child.id(), UUID.randomUUID().toString(),
        chosen.id(), questions, 0, clock.instant())));
  }

  /** The question with its choices in another order, because the right one is stored first. */
  StoryQuestion mixed(final StoryQuestion question) {
    final List<String> choices = new ArrayList<>(question.choices());
    Collections.shuffle(choices, random);
    return question.withChoices(choices);
  }

  /** The story being read, or null when none has been started. */
  RoundView current(final Player player) {
    final ReadingRound round = mongo.findById(play.child(player).id(), ReadingRound.class);
    return round == null ? null : view(round);
  }

  /**
   * Marks an answer. Sending the same one again returns the same result and pays nothing more.
   *
   * @param typed the choice, the word, or the number of the sentence; null to be shown the
   *     answer, which ends the question
   */
  Answered answer(final Player player, final String roundId, final int position, final int go,
      final String typed) {
    final Child child = play.child(player);
    final ReadingRound round = mongo.findById(child.id(), ReadingRound.class);
    if (round == null || !round.roundId().equals(roundId) || position < 0
        || position >= round.questions().size()) {
      throw moved();
    }
    final StoryQuestion question = round.questions().get(position);
    final Story story = shelf.get(round.storyId());
    final String id = Attempt.id(roundId, position, go);
    ReadingAttempt attempt = mongo.findById(id, ReadingAttempt.class);
    if (attempt == null) {
      if (position != round.position() || go != nextGo(round)) {
        throw moved();
      }
      final Given given =
          typed == null ? new Given(null, false, null) : mark(question, story, typed.strip());
      if (given.note() != null) {
        return new Answered(null, given.note(), null, 0, false, true, view(round));
      }
      attempt = record(child, roundId, position, go, story, question, given);
    }
    // As in PlayService, everything below can be done twice with the same result.
    points.add("reading:" + id, child, attempt.points(), "reading");
    final boolean finished = attempt.go() == 1 && attempt.right() && lastOne(child, story, attempt);
    if (finished) {
      points.add("story:" + child.id() + ":" + story.id(), child,
          points.allowed(child.id(), Points.SHINY), "story");
    }
    final boolean again = !attempt.right() && attempt.go() == 1 && attempt.typed() != null;
    if (!again) {
      mongo.updateFirst(Query.query(Criteria.where("_id").is(child.id()).and("roundId")
          .is(roundId).and("position").is(position)), new Update().inc("position", 1),
          ReadingRound.class);
    }
    return new Answered(attempt.right(), null, again ? null : explain(question, story),
        attempt.points(), finished, again, current(player));
  }

  /**
   * Counts one answer from a timed paper as a first go. Doing it again changes nothing.
   *
   * @param typed what was answered, or null when it was left out
   */
  ReadingAttempt count(final Child child, final String paperId, final int position,
      final String storyId, final StoryQuestion question, final String typed) {
    ReadingAttempt attempt =
        mongo.findById(Attempt.id(paperId, position, 1), ReadingAttempt.class);
    if (attempt == null) {
      final Story story = shelf.get(storyId);
      attempt = record(child, paperId, position, 1, story, question,
          onPaper(question, story, typed));
    }
    points.add("reading:" + attempt.id(), child, attempt.points(), "reading");
    return attempt;
  }

  /** One answer on a paper, marked. */
  Marked marked(final String storyId, final StoryQuestion question, final String typed) {
    final Story story = shelf.get(storyId);
    final Given given = onPaper(question, story, typed);
    return new Marked(question.type().label(), question.text(), given.words(), given.right(),
        explain(question, story));
  }

  private static Given onPaper(final StoryQuestion question, final Story story,
      final String typed) {
    final Given given =
        typed == null ? new Given(null, false, null) : mark(question, story, typed.strip());
    // A slip that a round would hand back is a wrong answer here.
    return given.note() == null ? given : new Given(typed, false, null);
  }

  Text text(final String storyId) {
    return text(shelf.get(storyId));
  }

  private static Text text(final Story story) {
    return new Text(story.id(), story.title(), story.from(), story.verse(), story.paragraphs());
  }

  private static Given mark(final StoryQuestion question, final Story story, final String typed) {
    return switch (question.ask()) {
      case CHOICE -> question.choices().contains(typed)
          ? new Given(typed, question.answers().contains(typed), null)
          : new Given(null, false, "Choose one of the answers.");
      case WORD -> {
        final String word = StoryBook.plain(typed);
        if (word.isEmpty() || word.contains(" ")) {
          yield new Given(null, false, "Type just one word from the story.");
        }
        // A slip of the keyboard is not a wrong answer, and nor is a word they made up.
        yield StoryBook.wordsOf(story.sentences()).contains(word)
            ? new Given(word, question.answers().contains(word), null)
            : new Given(null, false,
                "That word isn’t in the story. Check you’ve copied it exactly.");
      }
      case SENTENCE -> {
        final List<String> sentences = story.sentences();
        final int chosen = typed.matches("\\d{1,3}+") ? Integer.parseInt(typed) : -1;
        yield chosen >= 0 && chosen < sentences.size()
            ? new Given(sentences.get(chosen), question.evidence().contains(chosen), null)
            : new Given(null, false, "Click on a sentence in the story.");
      }
    };
  }

  /** Whether this answer was the one that finished the story, so that it is said only once. */
  private boolean lastOne(final Child child, final Story story, final ReadingAttempt attempt) {
    final List<ReadingAttempt> goes = shelf.firstGoes(child.id()).stream()
        .filter(go -> go.storyId().equals(story.id())).toList();
    final Past now = StoryPlanner.past(goes).get(story.id());
    final Past before = StoryPlanner.past(goes.stream()
        .filter(go -> !go.id().equals(attempt.id())).toList()).get(story.id());
    return now != null && now.finished(story) && (before == null || !before.finished(story));
  }

  private static Explained explain(final StoryQuestion question, final Story story) {
    return new Explained(question.answer(story), question.because(), question.evidence());
  }

  private ReadingAttempt record(final Child child, final String roundId, final int position,
      final int go, final Story story, final StoryQuestion question, final Given given) {
    final int worth = (go == 1 ? Points.FIRST_GO : Points.SECOND_LOOK) * WORTH;
    final ReadingAttempt attempt = new ReadingAttempt(Attempt.id(roundId, position, go),
        child.familyId(), child.id(), roundId, position, go, story.id(), story.title(),
        question.number(), question.type(), question.text(), question.answer(story),
        given.words(), given.right(), given.right() ? points.allowed(child.id(), worth) : 0,
        SchoolDay.today(clock).toString(), clock.instant());
    try {
      return mongo.insert(attempt);
    } catch (DuplicateKeyException sentTwice) {
      return mongo.findById(attempt.id(), ReadingAttempt.class);
    }
  }

  private int nextGo(final ReadingRound round) {
    return mongo.exists(WordLibrary.byId(Attempt.id(round.roundId(), round.position(), 1)),
        ReadingAttempt.class) ? 2 : 1;
  }

  private RoundView view(final ReadingRound round) {
    final Story story = shelf.get(round.storyId());
    final Text text = text(story);
    if (round.finished()) {
      final Map<Integer, List<ReadingAttempt>> goes = mongo.find(Query.query(
          Criteria.where("childId").is(round.childId()).and("roundId").is(round.roundId())),
          ReadingAttempt.class).stream().collect(Collectors.groupingBy(ReadingAttempt::position));
      final List<Marked> marks = new ArrayList<>();
      for (int position = 0; position < round.questions().size(); position++) {
        final StoryQuestion question = round.questions().get(position);
        goes.getOrDefault(position, List.of()).stream().filter(go -> go.go() == 1).findFirst()
            .ifPresent(go -> marks.add(new Marked(question.type().label(), question.text(),
                go.typed(), go.right(), explain(question, story))));
      }
      return new RoundView(round.roundId(), text, round.questions().size(), null, marks,
          goes.values().stream().flatMap(List::stream).mapToInt(ReadingAttempt::points).sum());
    }
    final StoryQuestion asked = round.questions().get(round.position());
    final int go = nextGo(round);
    final List<Integer> look = go == 1 ? List.of()
        : asked.evidence().stream().map(story::paragraphOf).distinct().toList();
    return new RoundView(round.roundId(), text, round.questions().size(),
        new Question(round.position(), go, asked.type().label(), asked.ask(), asked.text(),
            asked.choices(), go == 1 ? null : look.isEmpty() ? WHOLE_STORY : LOOK_AGAIN, look),
        List.of(), 0);
  }

  /** What a grown-up sees, with the skills and mistakes from the day after the one given. */
  Report report(final Child child, final String from) {
    final List<ReadingAttempt> all = shelf.firstGoes(child.id());
    final Map<String, Past> past = StoryPlanner.past(all);
    final List<Story> stories = shelf.forChild(child);
    final List<ReadingAttempt> lately =
        all.stream().filter(go -> go.day().compareTo(from) > 0).toList();
    final List<SkillView> skills =
        kinds(lately).stream().filter(skill -> skill.asked() > 0).toList();
    final List<Mistake> mistakes = lately.reversed().stream().filter(go -> !go.right())
        .limit(MAX_MISTAKES).map(go -> new Mistake(go.title(), go.type().label(), go.question(),
            go.typed(), go.answer(), go.day(), all.stream().anyMatch(later -> later.right()
                && later.storyId().equals(go.storyId()) && later.number() == go.number()
                && later.at().isAfter(go.at())))).toList();
    return new Report(past.size(), (int) stories.stream()
        .filter(story -> past.containsKey(story.id()) && past.get(story.id()).finished(story))
        .count(), shelf.weeksLeft(child), skills, mistakes, lately);
  }

  /** How a child has done at every kind of question, asked or not. */
  List<SkillView> kinds(final Child child) {
    return kinds(shelf.firstGoes(child.id()));
  }

  private static List<SkillView> kinds(final List<ReadingAttempt> all) {
    return Arrays.stream(Type.values()).map(type -> {
      final List<ReadingAttempt> goes = all.stream().filter(go -> go.type() == type).toList();
      return new SkillView(type.label(), goes.size(),
          (int) goes.stream().filter(ReadingAttempt::right).count());
    }).toList();
  }

  private static ResponseStatusException moved() {
    return new ResponseStatusException(HttpStatus.CONFLICT, "That story has moved on");
  }
}
