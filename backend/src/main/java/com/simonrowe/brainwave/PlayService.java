package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Round.Item;
import com.simonrowe.brainwave.Round.Kind;
import com.simonrowe.brainwave.RoundPlanner.Focus;
import com.simonrowe.brainwave.RoundPlanner.Known;
import com.simonrowe.brainwave.RoundPlanner.Why;
import com.simonrowe.brainwave.Sticker.State;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Runs the game. The browser says only what was typed; what is right, what it earns and what
 * comes next are all worked out here, and a spelling is not sent until it has been answered.
 */
@Service
public class PlayService {

  static final int PRACTICE_SIZE = 8;
  /** The Year 6 test has twenty words; a shorter one is kinder to a younger child. */
  static final int TEST_SIZE = 20;
  static final int SHORT_TEST_SIZE = 10;
  private static final int MAX_TYPED = 60;

  private final MongoTemplate mongo;
  private final WordLibrary words;
  private final Points points;
  private final Clock clock;
  private final Random random = new Random();

  public PlayService(final BrainwaveMongo mongo, final WordLibrary words, final Points points,
      final Clock clock) {
    this.mongo = mongo.template();
    this.words = words;
    this.points = points;
    this.clock = clock;
  }

  /** One of this week's words, on the home page where a child can learn it. */
  public record WeekWord(String text, String tricky, State state, boolean rightToday,
      String clip, int wordStartMs) {
  }

  /**
   * Everything the home page shows.
   *
   * @param playNext the subjects in the order to suggest them, least played today first
   * @param topic what a grown-up has chosen for next, or null
   * @param closed whether it is after this child's finishing time
   * @param trying whether this is a grown-up trying the game as the child
   */
  public record Home(String childId, String nickname, String mascot, int year, int week,
      int today, int dailyLimit, int best, List<WeekWord> words, int again, int got, int shiny,
      Focus suggestion, int testSize, List<Points.LeagueRow> league,
      List<Points.Winner> winners, List<Subject> playNext, Child.Topic topic,
      boolean closed, boolean trying) {
  }

  /** A sticker in the album. A word not yet met has only its number. */
  public record AlbumSticker(int number, String text, String tricky, State state, int misses) {
  }

  /** The album: the numbered list for the child's years, then everything else they have met. */
  public record Album(String band, List<AlbumSticker> list, List<AlbumSticker> extras) {
  }

  /**
   * The word being asked.
   *
   * @param go 1, or 2 for the second look
   * @param clip the recording's name, or null when the word has to be shown instead
   * @param show the word itself, only when there is no recording to say it
   * @param spaced whether the answer has a space in it, which on a laptop is otherwise the key
   *     that says the word again
   */
  public record Question(int position, int go, Why why, String sentence, String clip,
      int wordStartMs, String show, String tricky, boolean spaced) {
  }

  /** One finished word. */
  public record Marked(String text, String tricky, String typed, boolean right, State state) {
  }

  /** A round: a question while it is going, the marks once it is over. */
  public record RoundView(String roundId, Kind kind, int total, Question question,
      List<Marked> marks, int points) {
  }

  /**
   * What happened to an answer. In a test only {@code next} is filled in.
   *
   * @param again whether to have another look at the same word
   */
  public record Answered(Boolean right, String text, String tricky, String typed, int points,
      boolean shiny, boolean again, RoundView next) {
  }

  Child child(final Player player) {
    final Child child = mongo.findById(player.childId(), Child.class);
    if (child == null) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
    return child;
  }

  /** The child, when they may start something new. What is under way can always be finished. */
  Child starting(final Player player) {
    final Child child = child(player);
    if (child.closed(clock)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "That’s it for today. The game opens again in the morning.");
    }
    return child;
  }

  /** Lets go of what a grown-up chose, once a round of it has been played to the end. */
  void practised(final Child child, final Subject subject, final String key) {
    final Child.Topic topic = child.topic();
    if (topic != null && topic.subject() == subject && topic.key().equals(key)) {
      mongo.updateFirst(Query.query(Criteria.where("_id").is(child.id()).and("topic.key").is(key)),
          new Update().unset("topic"), Child.class);
    }
  }

  List<Child> family(final String familyId) {
    return mongo.find(Query.query(Criteria.where("familyId").is(familyId))
        .with(Sort.by("createdAt")), Child.class);
  }

  /** Keeps a child's first choice of secret pictures. False when some were already chosen. */
  boolean choosePictures(final String childId, final String pictureHash) {
    // One conditional update, so two laptops choosing together cannot both be told it worked.
    return mongo.updateFirst(Query.query(Criteria.where("_id").is(childId)
        .and("pictureHash").is(null)), new Update().set("pictureHash", pictureHash), Child.class)
        .getModifiedCount() == 1;
  }

  Home home(final Player player) {
    final Child child = child(player);
    final Known known = words.known(child);
    final Map<String, Word> school = words.byIds(known.school());
    final String today = known.today().toString();
    final List<WeekWord> week = known.school().stream().filter(school::containsKey).map(id -> {
      final Sticker sticker = known.stickers().get(id);
      final Word word = school.get(id);
      return new WeekWord(word.text(), word.tricky(),
          sticker == null ? State.NEED : sticker.state(),
          sticker != null && today.equals(sticker.lastRightOn()),
          word.spoken() ? word.clip().file() : null,
          word.spoken() ? word.clip().wordStartMs() : 0);
    }).toList();
    final List<Child> children = family(child.familyId());
    final Map<State, Long> states = known.stickers().values().stream()
        .collect(Collectors.groupingBy(Sticker::state, Collectors.counting()));
    return new Home(child.id(), child.nickname(), child.mascot(), child.year(),
        points.thisWeek(child.id()), points.today(child.id()), Points.DAILY_LIMIT,
        points.bestWeek(child.id()), week, RoundPlanner.due(known).size(),
        states.getOrDefault(State.GOT, 0L).intValue(),
        states.getOrDefault(State.SHINY, 0L).intValue(), suggestion(known), testSize(child),
        points.league(children), points.winners(children), playNext(child, known), child.topic(),
        child.closed(clock), Trials.is(child));
  }

  /** School words still needed come first, then whatever has been played least today. */
  private List<Subject> playNext(final Child child, final Known known) {
    final Query today = Query.query(Criteria.where("childId").is(child.id())
        .and("day").is(known.today().toString()).and("go").is(1));
    final Map<Subject, Double> rounds = new EnumMap<>(Subject.class);
    rounds.put(Subject.SPELLING, RoundPlanner.schoolNeeded(known).isEmpty()
        ? mongo.count(today, Attempt.class) / (double) PRACTICE_SIZE : -1);
    for (final Course course : Course.values()) {
      rounds.put(course.subject(), mongo.count(today, course.attempts())
          / (double) (SkillPlanner.SKILLS * SkillPlanner.EACH));
    }
    if (mongo.exists(StoryShelf.approvedFor(child), Story.class)) {
      rounds.put(Subject.READING,
          mongo.count(today, ReadingAttempt.class) / (double) StoryPlanner.ASKED);
    }
    return rounds.entrySet().stream().sorted(Map.Entry.comparingByValue())
        .map(Map.Entry::getKey).toList();
  }

  /** What to offer next. There is always something: new words, or old ones to keep shiny. */
  private static Focus suggestion(final Known known) {
    if (!RoundPlanner.schoolNeeded(known).isEmpty()) {
      return Focus.SCHOOL;
    }
    return RoundPlanner.due(known).isEmpty() ? Focus.NEW : Focus.AGAIN;
  }

  private static int testSize(final Child child) {
    return child.band().equals(WordBook.UPPER) ? TEST_SIZE : SHORT_TEST_SIZE;
  }

  Album album(final Player player) {
    final Child child = child(player);
    final Map<String, Sticker> stickers = words.stickersOf(child.id()).stream()
        .collect(Collectors.toMap(Sticker::wordId, sticker -> sticker));
    final List<AlbumSticker> list = mongo.find(Query.query(Criteria.where("band").is(child.band())
        .and("position").gt(0)).with(Sort.by("position")), Word.class).stream()
        .map(word -> sticker(word.position(), word, stickers.remove(word.id()))).toList();
    final List<AlbumSticker> extras = new ArrayList<>();
    words.byIds(stickers.keySet()).values().stream()
        .sorted(Comparator.comparing(word -> stickers.get(word.id()).firstSeenAt()))
        .forEach(word -> extras.add(
            sticker(list.size() + extras.size() + 1, word, stickers.get(word.id()))));
    return new Album(child.band(), list, extras);
  }

  private static AlbumSticker sticker(final int number, final Word word, final Sticker sticker) {
    return sticker == null ? new AlbumSticker(number, null, null, State.NEED, 0)
        : new AlbumSticker(number, word.text(), word.tricky(), sticker.state(), sticker.misses());
  }

  /**
   * Starts a round.
   *
   * @param pattern the only spelling pattern to use, or null for any
   */
  RoundView start(final Player player, final Kind kind, final Focus focus, final String pattern) {
    final Child child = starting(player);
    final Known known = pattern == null ? words.known(child) : words.known(child, pattern);
    final List<Item> items = kind == Kind.PRACTICE
        ? RoundPlanner.plan(known, focus, PRACTICE_SIZE)
        : RoundPlanner.test(spokenOnly(known), testSize(child), random);
    if (items.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "The words are still being recorded. Try again in a few minutes.");
    }
    final Round round = mongo.save(new Round(child.id(), UUID.randomUUID().toString(), kind,
        items, 0, clock.instant()));
    return view(child, round);
  }

  /** A test cannot show a word, so it uses only the ones that can be said. */
  private Known spokenOnly(final Known known) {
    final List<String> all = new ArrayList<>(known.statutory());
    all.addAll(known.extras());
    final Map<String, Word> held = words.byIds(all);
    return new Known(known.today(), List.of(),
        known.statutory().stream().filter(id -> held.get(id).spoken()).toList(),
        known.extras().stream().filter(id -> held.get(id).spoken()).toList(), known.stickers());
  }

  /** The round being played, or null when none has been started. */
  RoundView current(final Player player) {
    final Child child = child(player);
    final Round round = mongo.findById(child.id(), Round.class);
    return round == null ? null : view(child, round);
  }

  /** Marks an answer. Sending the same one again returns the same result and pays nothing more. */
  Answered answer(final Player player, final String roundId, final int position, final int go,
      final String typed) {
    final Child child = child(player);
    final Round round = mongo.findById(child.id(), Round.class);
    if (round == null || !round.roundId().equals(roundId) || position < 0
        || position >= round.items().size()) {
      throw moved();
    }
    if (typed == null || typed.isBlank() || typed.length() > MAX_TYPED) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type the word first");
    }
    final Word word = words.find(round.items().get(position).wordId())
        .orElseThrow(PlayService::moved);
    final String id = Attempt.id(roundId, position, go);
    Attempt attempt = mongo.findById(id, Attempt.class);
    if (attempt == null) {
      if (position != round.position() || go != nextGo(round)) {
        throw moved();
      }
      final boolean right =
          WordBook.normalise(typed).equals(WordBook.normalise(word.text()));
      final int worth = go == 1 ? Points.FIRST_GO : Points.SECOND_LOOK;
      attempt = record(new Attempt(id, child.familyId(), child.id(), roundId, position, go,
          round.kind(), word.id(), word.pattern(), typed.strip(), right,
          right ? points.allowed(child.id(), worth) : 0,
          SchoolDay.today(clock).toString(), clock.instant()));
    }
    // Everything below can be done twice with the same result, so an answer whose request was
    // cut off part way is completed when the browser sends it again.
    points.add(id, child, attempt.points(), "word");
    final boolean shiny = attempt.go() == 1 && updateSticker(child, attempt);
    final boolean again =
        round.kind() == Kind.PRACTICE && !attempt.right() && attempt.go() == 1;
    if (!again) {
      advance(child.id(), roundId, position);
      finishedTopic(child, round, position);
    }
    final RoundView next = current(player);
    return round.kind() == Kind.TEST
        ? new Answered(null, null, null, null, 0, false, false, next)
        : new Answered(attempt.right(), word.text(), word.tricky(), attempt.typed(),
            attempt.points(), shiny, again, next);
  }

  /** Reports a recording that sounded wrong and moves on, with nothing won or lost. */
  RoundView soundedWrong(final Player player, final String roundId, final int position) {
    final Child child = child(player);
    final Round round = mongo.findById(child.id(), Round.class);
    if (round == null || !round.roundId().equals(roundId) || position != round.position()
        || round.finished()) {
      throw moved();
    }
    // Every family shares the words, so a grown-up trying the game out leaves them as they are.
    if (!Trials.is(child)) {
      words.setProblem(round.items().get(position).wordId(), Word.SOUNDED_WRONG);
    }
    advance(child.id(), roundId, position);
    return current(player);
  }

  private Attempt record(final Attempt attempt) {
    try {
      return mongo.insert(attempt);
    } catch (DuplicateKeyException sentTwice) {
      return mongo.findById(attempt.id(), Attempt.class);
    }
  }

  /** Whether this answer turned the sticker shiny. */
  private boolean updateSticker(final Child child, final Attempt attempt) {
    final String id = Sticker.id(child.id(), attempt.wordId());
    final Sticker held = mongo.findById(id, Sticker.class);
    final Sticker before = held != null ? held
        : Sticker.needed(child.familyId(), child.id(), attempt.wordId(), attempt.at());
    if (!attempt.id().equals(before.lastAttempt())) {
      mongo.save(before.after(attempt.right(), LocalDate.parse(attempt.day()),
          attempt.at(), attempt.id()));
    }
    final Sticker after = mongo.findById(id, Sticker.class);
    final boolean turned = before.state() == State.GOT && after.state() == State.SHINY;
    if (after.state() == State.SHINY && attempt.id().equals(after.lastAttempt())) {
      points.add("shiny:" + id, child, points.allowed(child.id(), Points.SHINY), "shiny");
    }
    return turned;
  }

  private void finishedTopic(final Child child, final Round round, final int position) {
    if (child.topic() == null || position < round.items().size() - 1) {
      return;
    }
    final List<String> patterns = words.byIds(round.items().stream().map(Item::wordId).toList())
        .values().stream().map(Word::pattern).distinct().toList();
    if (patterns.size() == 1) {
      practised(child, Subject.SPELLING, patterns.getFirst());
    }
  }

  private void advance(final String childId, final String roundId, final int position) {
    mongo.updateFirst(Query.query(Criteria.where("_id").is(childId).and("roundId").is(roundId)
        .and("position").is(position)), new Update().inc("position", 1), Round.class);
  }

  private int nextGo(final Round round) {
    return mongo.exists(WordLibrary.byId(
        Attempt.id(round.roundId(), round.position(), 1)), Attempt.class) ? 2 : 1;
  }

  private RoundView view(final Child child, final Round round) {
    if (round.finished()) {
      return finished(child, round);
    }
    final Item item = round.items().get(round.position());
    final Word word = words.find(item.wordId()).orElseThrow(PlayService::moved);
    final Question question = new Question(round.position(), nextGo(round),
        round.kind() == Kind.TEST ? null : item.why(),
        word.sentence() == null ? null : WordWriter.gapped(word.text(), word.sentence()),
        word.spoken() ? word.clip().file() : null,
        word.spoken() ? word.clip().wordStartMs() : 0,
        word.spoken() ? null : word.text(), word.spoken() ? null : word.tricky(),
        word.text().contains(" "));
    return new RoundView(round.roundId(), round.kind(), round.items().size(), question,
        List.of(), 0);
  }

  private RoundView finished(final Child child, final Round round) {
    final List<Attempt> attempts = mongo.find(Query.query(
        Criteria.where("childId").is(child.id()).and("roundId").is(round.roundId())),
        Attempt.class);
    final Map<Integer, Attempt> first = attempts.stream().filter(attempt -> attempt.go() == 1)
        .collect(Collectors.toMap(Attempt::position, attempt -> attempt));
    final List<String> ids = round.items().stream().map(Item::wordId).toList();
    final Map<String, Word> held = words.byIds(ids);
    final List<Marked> marks = new ArrayList<>();
    for (int position = 0; position < ids.size(); position++) {
      final Attempt attempt = first.get(position);
      final Word word = held.get(ids.get(position));
      // A word reported as sounding wrong has no answer, so it is left out of the marks.
      if (attempt != null && word != null) {
        final Sticker sticker =
            mongo.findById(Sticker.id(child.id(), word.id()), Sticker.class);
        marks.add(new Marked(word.text(), word.tricky(), attempt.typed(), attempt.right(),
            sticker == null ? State.NEED : sticker.state()));
      }
    }
    return new RoundView(round.roundId(), round.kind(), round.items().size(), null, marks,
        attempts.stream().mapToInt(Attempt::points).sum());
  }

  private static ResponseStatusException moved() {
    return new ResponseStatusException(HttpStatus.CONFLICT, "That round has moved on");
  }
}
