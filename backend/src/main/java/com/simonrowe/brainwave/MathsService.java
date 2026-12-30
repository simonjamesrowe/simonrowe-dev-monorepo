package com.simonrowe.brainwave;

import com.simonrowe.brainwave.MathsRound.Item;
import com.simonrowe.brainwave.Round.Kind;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.maths.MathsQuestion;
import com.simonrowe.brainwave.maths.MathsQuestion.Verdict;
import com.simonrowe.brainwave.maths.Picture;
import com.simonrowe.brainwave.maths.Skill;
import com.simonrowe.brainwave.maths.Skills;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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
 * Runs the maths game, by the same rules as {@link PlayService}: the browser says only what was
 * typed, an answer sent twice pays once, and neither an answer nor how to work it out is sent
 * until the question is over.
 */
@Service
public class MathsService {

  /** A question worked out on paper takes longer, so it earns double. */
  static final int NOTEPAD = 2;
  private static final int MAX_MISTAKES = 40;

  private final MongoTemplate mongo;
  private final PlayService play;
  private final Points points;
  private final Clock clock;
  private final Random random = new Random();

  public MathsService(final BrainwaveMongo mongo, final PlayService play, final Points points,
      final Clock clock) {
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
   */
  public record Question(int position, int go, String skill, boolean notepad, String text,
      Picture picture, MathsQuestion.Ask ask, List<String> choices, String before, String after,
      String hint) {
  }

  /** How a question should have been worked out. */
  public record Method(String answer, List<String> steps, String layout) {
  }

  /** One finished question. */
  public record Marked(String key, String skill, String text, Picture picture, String before,
      String after, String typed, boolean right, State state, Method method) {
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
  record Report(Overview overview, List<Mistake> mistakes, List<MathsAttempt> firstGoes) {
  }

  Overview overview(final Player player) {
    return overview(play.child(player));
  }

  private Overview overview(final Child child) {
    final Map<String, MathsProgress> known = known(child.id());
    final List<Skill> all = Skills.in(child.year());
    final List<Strand> strands = all.stream().map(Skill::strand).distinct()
        .map(strand -> new Strand(strand, all.stream()
            .filter(skill -> skill.strand().equals(strand))
            .map(skill -> new SkillView(skill.key(), skill.name(), skill.notepad(),
                state(known, skill.key()), known.containsKey(skill.key()))).toList()))
        .toList();
    return new Overview(strands,
        (int) all.stream().filter(skill -> state(known, skill.key()) != State.NEED).count(),
        all.size(), (int) all.stream().filter(Skill::arithmetic).count());
  }

  /** What a grown-up sees, from the day after the one given. */
  Report report(final Child child, final String from) {
    final List<MathsAttempt> goes = mongo.find(Query.query(Criteria.where("childId")
        .is(child.id()).and("day").gt(from).and("go").is(1))
        .with(Sort.by(Sort.Direction.DESC, "at")), MathsAttempt.class);
    final List<Mistake> mistakes = goes.stream().filter(found -> !found.right())
        .limit(MAX_MISTAKES).map(found -> new Mistake(Skills.named(found.skill()).name(),
            found.question(), found.typed(), found.answer(), found.day(),
            goes.stream().anyMatch(later -> later.skill().equals(found.skill())
                && later.right() && later.at().isAfter(found.at())))).toList();
    return new Report(overview(child), mistakes, goes);
  }

  /** Starts a round. A chosen skill fills the whole of it; otherwise it is a mixture. */
  RoundView start(final Player player, final Kind kind, final String skill) {
    final Child child = play.child(player);
    final List<Skill> all = Skills.in(child.year());
    final Skill chosen = skill == null ? null : all.stream()
        .filter(found -> found.key().equals(skill)).findFirst().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such skill"));
    final Map<String, MathsProgress> known = known(child.id());
    final List<Item> items = kind == Kind.TEST ? MathsPlanner.test(all, known, random)
        : MathsPlanner.practice(all, known, chosen, SchoolDay.today(clock), random);
    return view(mongo.save(new MathsRound(child.id(), UUID.randomUUID().toString(), kind, items,
        0, clock.instant())));
  }

  /** The round being played, or null when none has been started. */
  RoundView current(final Player player) {
    final MathsRound round = mongo.findById(play.child(player).id(), MathsRound.class);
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
    final MathsRound round = mongo.findById(child.id(), MathsRound.class);
    if (round == null || !round.roundId().equals(roundId) || position < 0
        || position >= round.items().size()) {
      throw moved();
    }
    final Item item = round.items().get(position);
    final MathsQuestion question = item.question();
    final String id = Attempt.id(roundId, position, go);
    MathsAttempt attempt = mongo.findById(id, MathsAttempt.class);
    if (attempt == null) {
      if (position != round.position() || go != nextGo(round)) {
        throw moved();
      }
      final Verdict verdict = typed == null ? Verdict.WRONG : question.mark(typed);
      if (verdict == Verdict.UNREADABLE || verdict == Verdict.ALMOST) {
        return new Answered(null, verdict == Verdict.ALMOST ? question.almost()
            : "Type a number, such as 24, 3.5 or 3/4.", null, 0, null, true, view(round));
      }
      final boolean right = verdict == Verdict.RIGHT;
      final int worth = (go == 1 ? Points.FIRST_GO : Points.SECOND_LOOK)
          * (Skills.named(item.skill()).notepad() ? NOTEPAD : 1);
      attempt = record(new MathsAttempt(id, child.familyId(), child.id(), roundId, position, go,
          round.kind(), item.skill(), inWords(question), question.answer(),
          typed == null ? null : typed.strip(), right,
          right ? points.allowed(child.id(), worth) : 0, SchoolDay.today(clock).toString(),
          clock.instant()));
    }
    // As in PlayService, everything below can be done twice with the same result.
    points.add("maths:" + id, child, attempt.points(), "maths");
    final State became = attempt.go() == 1 ? updateSkill(child, attempt) : null;
    final boolean again = round.kind() == Kind.PRACTICE && !attempt.right()
        && attempt.go() == 1 && attempt.typed() != null;
    if (!again) {
      mongo.updateFirst(Query.query(Criteria.where("_id").is(child.id()).and("roundId")
          .is(roundId).and("position").is(position)), new Update().inc("position", 1),
          MathsRound.class);
    }
    final RoundView next = current(player);
    return round.kind() == Kind.TEST ? new Answered(null, null, null, 0, null, false, next)
        : new Answered(attempt.right(), null, again ? null : method(question), attempt.points(),
            became, again, next);
  }

  /** The question with its picture described, so it still makes sense to a grown-up later. */
  private static String inWords(final MathsQuestion question) {
    return question.picture() == null ? question.text()
        : question.text() + " " + question.picture().description();
  }

  private static Method method(final MathsQuestion question) {
    return new Method(question.answer(), question.steps(), question.layout());
  }

  private MathsAttempt record(final MathsAttempt attempt) {
    try {
      return mongo.insert(attempt);
    } catch (DuplicateKeyException sentTwice) {
      return mongo.findById(attempt.id(), MathsAttempt.class);
    }
  }

  /** Counts a first go, and returns the state if this is the one that moved the skill up. */
  private State updateSkill(final Child child, final MathsAttempt attempt) {
    final String id = MathsProgress.id(child.id(), attempt.skill());
    final MathsProgress held = mongo.findById(id, MathsProgress.class);
    final MathsProgress before =
        held == null ? MathsProgress.none(child, attempt.skill()) : held;
    if (attempt.id().equals(before.lastAttempt())) {
      payForShiny(child, before);
      return null;
    }
    final MathsProgress after = before.after(attempt.right(), LocalDate.parse(attempt.day()),
        attempt.at(), attempt.id());
    mongo.save(after);
    payForShiny(child, after);
    return after.state() == before.state() ? null : after.state();
  }

  private void payForShiny(final Child child, final MathsProgress progress) {
    if (progress.state() == State.SHINY) {
      points.add("maths-shiny:" + progress.id(), child,
          points.allowed(child.id(), Points.SHINY), "shiny");
    }
  }

  private int nextGo(final MathsRound round) {
    return mongo.exists(WordLibrary.byId(Attempt.id(round.roundId(), round.position(), 1)),
        MathsAttempt.class) ? 2 : 1;
  }

  private Map<String, MathsProgress> known(final String childId) {
    return mongo.find(Query.query(Criteria.where("childId").is(childId)), MathsProgress.class)
        .stream().collect(Collectors.toMap(MathsProgress::skill, progress -> progress));
  }

  private static State state(final Map<String, MathsProgress> known, final String skill) {
    return known.containsKey(skill) ? known.get(skill).state() : State.NEED;
  }

  private RoundView view(final MathsRound round) {
    final int notepad = (int) round.items().stream()
        .filter(item -> Skills.named(item.skill()).notepad()).count();
    if (round.finished()) {
      final List<MathsAttempt> attempts = mongo.find(Query.query(Criteria.where("childId")
          .is(round.childId()).and("roundId").is(round.roundId())), MathsAttempt.class);
      return new RoundView(round.roundId(), round.kind(), round.items().size(), notepad, null,
          marks(round, attempts), attempts.stream().mapToInt(MathsAttempt::points).sum());
    }
    final Item item = round.items().get(round.position());
    final Skill skill = Skills.named(item.skill());
    final MathsQuestion asked = item.question();
    final int go = nextGo(round);
    return new RoundView(round.roundId(), round.kind(), round.items().size(), notepad,
        new Question(round.position(), go, skill.name(), skill.notepad(), asked.text(),
            asked.picture(), asked.ask(), asked.choices(), asked.before(), asked.after(),
            go == 1 ? null : asked.hint()), List.of(), 0);
  }

  private List<Marked> marks(final MathsRound round, final List<MathsAttempt> attempts) {
    final Map<Integer, MathsAttempt> first = attempts.stream()
        .filter(attempt -> attempt.go() == 1)
        .collect(Collectors.toMap(MathsAttempt::position, attempt -> attempt));
    final Map<String, MathsProgress> known = known(round.childId());
    final List<Marked> marks = new ArrayList<>();
    for (int position = 0; position < round.items().size(); position++) {
      final Item item = round.items().get(position);
      final MathsQuestion asked = item.question();
      final MathsAttempt attempt = first.get(position);
      if (attempt != null) {
        marks.add(new Marked(item.skill(), Skills.named(item.skill()).name(), asked.text(),
            asked.picture(), asked.before(), asked.after(), attempt.typed(), attempt.right(),
            state(known, item.skill()), method(asked)));
      }
    }
    return marks;
  }

  private static ResponseStatusException moved() {
    return new ResponseStatusException(HttpStatus.CONFLICT, "That round has moved on");
  }
}
