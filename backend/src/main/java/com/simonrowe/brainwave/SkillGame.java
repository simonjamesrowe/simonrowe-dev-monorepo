package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Round.Kind;
import com.simonrowe.brainwave.SkillRound.Item;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.skills.Picture;
import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.SkillQuestion;
import com.simonrowe.brainwave.skills.SkillQuestion.Verdict;
import com.simonrowe.brainwave.skills.Skills;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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
 * Runs maths and grammar, by the same rules as {@link PlayService}: the browser says only what
 * was typed, an answer sent twice pays once, and neither an answer nor how to work it out is sent
 * until the question is over.
 */
public abstract class SkillGame {

  /** A question worked out on paper takes longer, so it earns double. */
  static final int NOTEPAD = 2;
  private static final int MAX_MISTAKES = 40;
  private static final int MAX_TYPED = 400;
  /** How long a question is kept from coming round again, unless there is nothing else. */
  private static final int SEEN_DAYS = 28;

  private final Course course;
  private final MongoTemplate mongo;
  private final PlayService play;
  private final Points points;
  private final Clock clock;
  private final Random random = new Random();

  /** The subject comes from {@link MathsGame} or {@link GrammarGame}. */
  protected SkillGame(final Course course, final BrainwaveMongo mongo, final PlayService play,
      final Points points, final Clock clock) {
    this.course = course;
    this.mongo = mongo.template();
    this.play = play;
    this.points = points;
    this.clock = clock;
  }

  /** One skill to choose. */
  public record SkillView(String key, String name, boolean notepad, State state, boolean started) {
  }

  /** A part of the curriculum. */
  public record Strand(String name, List<SkillView> skills) {
  }

  /** The maths page. */
  public record Overview(List<Strand> strands, int got, int total, int testSize) {
  }

  /**
   * The question being asked.
   *
   * @param go 1, or 2 for the second go, which comes with a hint
   * @param fresh whether this is the first they have been asked on the skill, so that it is
   *     explained before it is asked
   * @param passage the sentence being asked about, or null
   * @param picks how many of its words to click on
   */
  public record Question(int position, int go, String key, String skill, boolean fresh,
      boolean notepad, String text, Picture picture, SkillQuestion.Ask ask, List<String> choices,
      String before, String after, String passage, int picks, String hint) {

    static Question of(final int position, final int go, final boolean fresh, final Item item) {
      final Skill skill = Skills.named(item.skill());
      final SkillQuestion asked = item.question();
      return new Question(position, go, skill.key(), skill.name(), fresh, skill.notepad(),
          asked.text(), asked.picture(), asked.ask(), asked.choices(), asked.before(),
          asked.after(), asked.passage(), asked.spots().size(), go == 1 ? null : asked.hint());
    }
  }

  /** How a question should have been worked out. */
  public record Method(String answer, List<String> steps, String layout) {
  }

  /** One finished question. */
  public record Marked(String key, String skill, String text, Picture picture, String before,
      String after, String passage, String typed, boolean right, State state, Method method) {
  }

  /**
   * A round: a question while it is going, the marks once it is over.
   *
   * @param notepad how many of its questions need working out on paper
   */
  public record RoundView(String roundId, Kind kind, int total, int notepad, Question question,
      List<Marked> marks, int points) {
  }

  /**
   * What happened to an answer. In a test only {@code note} and {@code next} are filled in.
   *
   * @param note why the answer was not marked, when it did not use up a go
   * @param method set once the question is over
   * @param became the state this answer moved the skill up to, or null
   * @param again whether to have a second go at the same question
   */
  public record Answered(Boolean right, String note, Method method, int points, State became,
      boolean again, RoundView next) {
  }

  /** A mistake for a grown-up to see. {@code typed} is null when they asked to be shown. */
  public record Mistake(String skill, String question, String typed, String answer, String day,
      boolean rightSince) {
  }

  /** One child's maths for a grown-up. */
  record Report(Overview overview, List<Mistake> mistakes, List<SkillAttempt> firstGoes) {
  }

  Overview overview(final Player player) {
    return overview(play.child(player));
  }

  Overview overview(final Child child) {
    final Map<String, SkillProgress> known = known(child.id());
    final List<Skill> all = course.skills(child.year());
    final List<Strand> strands = all.stream().map(Skill::strand).distinct()
        .map(strand -> new Strand(strand, all.stream()
            .filter(skill -> skill.strand().equals(strand))
            .map(skill -> new SkillView(skill.key(), skill.name(), skill.notepad(),
                state(known, skill.key()), known.containsKey(skill.key()))).toList()))
        .toList();
    return new Overview(strands,
        (int) all.stream().filter(skill -> state(known, skill.key()) != State.NEED).count(),
        all.size(), (int) all.stream().filter(Skill::tested).count());
  }

  /** What a grown-up sees, from the day after the one given. */
  Report report(final Child child, final String from) {
    final List<SkillAttempt> goes = firstGoesSince(child, from);
    final List<Mistake> mistakes = goes.stream().filter(found -> !found.right())
        .limit(MAX_MISTAKES).map(found -> new Mistake(Skills.named(found.skill()).name(),
            found.question(), found.typed(), found.answer(), found.day(),
            goes.stream().anyMatch(later -> later.skill().equals(found.skill())
                && later.right() && later.at().isAfter(found.at())))).toList();
    return new Report(overview(child), mistakes, goes);
  }

  /** Starts a round. A chosen skill fills the whole of it; otherwise it is a mixture. */
  RoundView start(final Player player, final Kind kind, final String skill) {
    final Child child = play.starting(player);
    final List<Skill> all = course.skills(child.year());
    final Skill chosen = skill == null ? null : all.stream()
        .filter(found -> found.key().equals(skill)).findFirst().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such skill"));
    final Map<String, SkillProgress> known = known(child.id());
    final Set<String> seen = seen(child);
    final List<Item> items = kind == Kind.TEST ? SkillPlanner.test(all, known, seen, random)
        : SkillPlanner.practice(all, known, seen, chosen, SchoolDay.today(clock), random);
    return view(mongo.save(new SkillRound(child.id(), UUID.randomUUID().toString(), kind, items,
        0, clock.instant()), course.rounds()));
  }

  /** The round being played, or null when none has been started. */
  RoundView current(final Player player) {
    final SkillRound round = round(play.child(player));
    return round == null ? null : view(round);
  }

  /**
   * Marks an answer. Sending the same one again returns the same result and pays nothing more.
   *
   * @param typed the answer, or null to be shown how it is done, which ends the question
   */
  Answered answer(final Player player, final String roundId, final int position, final int go,
      final String typed) {
    final Child child = play.child(player);
    final SkillRound round = round(child);
    if (round == null || !round.roundId().equals(roundId) || position < 0
        || position >= round.items().size()) {
      throw moved();
    }
    final Item item = round.items().get(position);
    final SkillQuestion question = item.question();
    final String id = Attempt.id(roundId, position, go);
    SkillAttempt attempt = mongo.findById(id, SkillAttempt.class, course.attempts());
    if (attempt == null) {
      if (position != round.position() || go != nextGo(round)) {
        throw moved();
      }
      if (typed != null && typed.length() > MAX_TYPED) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That is too long an answer");
      }
      final Verdict verdict = typed == null ? Verdict.WRONG : question.mark(typed);
      if (verdict == Verdict.UNREADABLE || verdict == Verdict.ALMOST) {
        return new Answered(null, question.note(verdict, typed), null, 0, null, true, view(round));
      }
      attempt = record(child, round.kind(), roundId, position, go, item, typed,
          verdict == Verdict.RIGHT);
    }
    // As in PlayService, everything below can be done twice with the same result.
    final State became = settle(child, attempt);
    final boolean again = round.kind() == Kind.PRACTICE && !attempt.right()
        && attempt.go() == 1 && attempt.typed() != null;
    if (!again) {
      mongo.updateFirst(Query.query(Criteria.where("_id").is(child.id()).and("roundId")
          .is(roundId).and("position").is(position)), new Update().inc("position", 1),
          SkillRound.class, course.rounds());
      if (position == round.items().size() - 1 && round.items().stream()
          .allMatch(each -> each.skill().equals(item.skill()))) {
        play.practised(child, course.subject(), item.skill());
      }
    }
    final RoundView next = current(player);
    return round.kind() == Kind.TEST ? new Answered(null, null, null, 0, null, false, next)
        : new Answered(attempt.right(), null, again ? null : method(question), attempt.points(),
            became, again, next);
  }

  /**
   * Counts one answer from a timed paper as a first go. Doing it again changes nothing.
   *
   * @param typed what was answered, or null when it was left out
   */
  SkillAttempt count(final Child child, final String paperId, final int position, final Item item,
      final String typed) {
    final String id = Attempt.id(paperId, position, 1);
    SkillAttempt attempt = mongo.findById(id, SkillAttempt.class, course.attempts());
    if (attempt == null) {
      final boolean given = typed != null && !typed.isBlank();
      attempt = record(child, Kind.TEST, paperId, position, 1, item, given ? typed : null,
          given && onPaper(item.question(), typed));
    }
    settle(child, attempt);
    return attempt;
  }

  /** What a child has been asked lately, so that something else is asked first. */
  Set<String> seen(final Child child) {
    return firstGoesSince(child, SchoolDay.today(clock).minusDays(SEEN_DAYS).toString()).stream()
        .map(SkillAttempt::question).collect(Collectors.toSet());
  }

  private List<SkillAttempt> firstGoesSince(final Child child, final String from) {
    return mongo.find(Query.query(Criteria.where("childId").is(child.id()).and("day").gt(from)
        .and("go").is(1)).with(Sort.by(Sort.Direction.DESC, "at")), SkillAttempt.class,
        course.attempts());
  }

  private SkillRound round(final Child child) {
    return mongo.findById(child.id(), SkillRound.class, course.rounds());
  }

  private static Method method(final SkillQuestion question) {
    return new Method(question.answer(), question.steps(), question.layout());
  }

  /** Keeps an answer. The same one sent twice at once is kept once. */
  private SkillAttempt record(final Child child, final Kind kind, final String roundId,
      final int position, final int go, final Item item, final String typed,
      final boolean right) {
    final String id = Attempt.id(roundId, position, go);
    final int worth = (go == 1 ? Points.FIRST_GO : Points.SECOND_LOOK)
        * (Skills.named(item.skill()).notepad() ? NOTEPAD : 1);
    final SkillAttempt attempt = new SkillAttempt(id, child.familyId(), child.id(), roundId,
        position, go, kind, item.skill(), item.question().inWords(),
        item.question().answer(), typed == null ? null : item.question().said(typed), right,
        right ? points.allowed(child.id(), worth) : 0, SchoolDay.today(clock).toString(),
        clock.instant());
    try {
      return mongo.insert(attempt, course.attempts());
    } catch (DuplicateKeyException sentTwice) {
      return mongo.findById(id, SkillAttempt.class, course.attempts());
    }
  }

  /** Pays for an answer and counts it, and returns the state it moved the skill up to, if any. */
  private State settle(final Child child, final SkillAttempt attempt) {
    points.add(course.key() + ":" + attempt.id(), child, attempt.points(), course.key());
    return attempt.go() == 1 ? updateSkill(child, attempt) : null;
  }

  /** Counts a first go, and returns the state if this is the one that moved the skill up. */
  private State updateSkill(final Child child, final SkillAttempt attempt) {
    final String id = SkillProgress.id(child.id(), attempt.skill());
    final SkillProgress held = mongo.findById(id, SkillProgress.class,
        course.progress());
    final SkillProgress before =
        held == null ? SkillProgress.none(child, attempt.skill()) : held;
    if (attempt.id().equals(before.lastAttempt())) {
      payForShiny(child, before);
      return null;
    }
    final SkillProgress after = before.after(attempt.right(), LocalDate.parse(attempt.day()),
        attempt.at(), attempt.id());
    mongo.save(after, course.progress());
    payForShiny(child, after);
    return after.state() == before.state() ? null : after.state();
  }

  private void payForShiny(final Child child, final SkillProgress progress) {
    if (progress.state() == State.SHINY) {
      points.add(course.key() + "-shiny:" + progress.id(), child,
          points.allowed(child.id(), Points.SHINY), "shiny");
    }
  }

  private int nextGo(final SkillRound round) {
    return mongo.exists(WordLibrary.byId(Attempt.id(round.roundId(), round.position(), 1)),
        SkillAttempt.class, course.attempts()) ? 2 : 1;
  }

  private boolean met(final String childId, final String skill) {
    return mongo.exists(WordLibrary.byId(SkillProgress.id(childId, skill)), SkillProgress.class,
        course.progress());
  }

  private Map<String, SkillProgress> known(final String childId) {
    return mongo.find(Query.query(Criteria.where("childId").is(childId)), SkillProgress.class,
        course.progress()).stream()
        .collect(Collectors.toMap(SkillProgress::skill, progress -> progress));
  }

  private static State state(final Map<String, SkillProgress> known, final String skill) {
    return known.containsKey(skill) ? known.get(skill).state() : State.NEED;
  }

  private RoundView view(final SkillRound round) {
    final int notepad = (int) round.items().stream()
        .filter(item -> Skills.named(item.skill()).notepad()).count();
    if (round.finished()) {
      final List<SkillAttempt> attempts = mongo.find(Query.query(Criteria.where("childId")
          .is(round.childId()).and("roundId").is(round.roundId())), SkillAttempt.class,
          course.attempts());
      return new RoundView(round.roundId(), round.kind(), round.items().size(), notepad, null,
          marks(round, attempts), attempts.stream().mapToInt(SkillAttempt::points).sum());
    }
    final Item item = round.items().get(round.position());
    return new RoundView(round.roundId(), round.kind(), round.items().size(), notepad,
        Question.of(round.position(), nextGo(round),
            round.kind() == Kind.PRACTICE && !met(round.childId(), item.skill()), item),
        List.of(), 0);
  }

  private List<Marked> marks(final SkillRound round, final List<SkillAttempt> attempts) {
    final Map<Integer, SkillAttempt> first = attempts.stream()
        .filter(attempt -> attempt.go() == 1)
        .collect(Collectors.toMap(SkillAttempt::position, attempt -> attempt));
    final Map<String, SkillProgress> known = known(round.childId());
    final List<Marked> marks = new ArrayList<>();
    for (int position = 0; position < round.items().size(); position++) {
      final Item item = round.items().get(position);
      final SkillAttempt attempt = first.get(position);
      if (attempt != null) {
        marks.add(marked(item, attempt.typed(), attempt.right(), state(known, item.skill())));
      }
    }
    return marks;
  }

  /** One answer on a paper, marked. A paper does not say how the skill now stands. */
  static Marked marked(final Item item, final String typed) {
    final boolean given = typed != null;
    return marked(item, given ? item.question().said(typed) : null,
        given && onPaper(item.question(), typed), State.NEED);
  }

  private static Marked marked(final Item item, final String said, final boolean right,
      final State state) {
    final SkillQuestion asked = item.question();
    return new Marked(item.skill(), Skills.named(item.skill()).name(), asked.text(),
        asked.picture(), asked.before(), asked.after(), asked.passage(), said, right, state,
        method(asked));
  }

  /** As the real papers are marked: the right amount will do, unless it says which form to use. */
  private static boolean onPaper(final SkillQuestion question, final String typed) {
    final Verdict verdict = question.mark(typed);
    return verdict == Verdict.RIGHT || verdict == Verdict.ALMOST && !question.simplest();
  }

  private static ResponseStatusException moved() {
    return new ResponseStatusException(HttpStatus.CONFLICT, "That round has moved on");
  }
}
