package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Grown-ups telling a child well done. The child's page asks for them every few seconds, so one
 * arrives while they play; that needs no connection to be held open and nothing to reconnect.
 */
@RestController
@RequestMapping("/api/brainwave")
public class PraiseController {

  private static final int MAX_TEXT = 140;
  private static final int MAX_WAITING = 10;
  private static final int SHOWN = 5;

  private final MongoTemplate mongo;
  private final BrainwaveFamilyService families;
  private final Clock clock;

  public PraiseController(final BrainwaveMongo mongo, final BrainwaveFamilyService families,
      final Clock clock) {
    this.mongo = mongo.template();
    this.families = families;
    this.clock = clock;
  }

  /** What to say, and how to sign it. */
  public record NewPraise(String text, String signed) {
  }

  /**
   * What a grown-up sent.
   *
   * @param seenOn the day the child saw it, or null while it is waiting
   */
  public record SentPraise(String text, String signed, String seenOn) {
  }

  /** What a child is shown. */
  public record WaitingPraise(String id, String text, String signed) {
  }

  /** The last few, from every grown-up, newest first. */
  @GetMapping("/family/children/{id}/praise")
  public List<SentPraise> sent(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id) {
    final Child child = families.child(grownUp.familyId(), id);
    return mongo.find(Query.query(Criteria.where("childId").is(child.id()))
        .with(Sort.by(Sort.Direction.DESC, "sentAt")).limit(SHOWN), Praise.class).stream()
        .map(praise -> new SentPraise(praise.text(), praise.signed(), praise.seenAt() == null
            ? null : praise.seenAt().atZone(SchoolDay.LONDON).toLocalDate().toString())).toList();
  }

  @PostMapping("/family/children/{id}/praise")
  public List<SentPraise> send(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id, @RequestBody final NewPraise request) {
    final Child child = families.child(grownUp.familyId(), id);
    final String text = request.text() == null ? "" : request.text().strip();
    if (text.isEmpty() || text.length() > MAX_TEXT) {
      throw BrainwaveFamilyService.bad("Write up to " + MAX_TEXT + " letters");
    }
    final String signed = Helpers.name(request.signed());
    if (mongo.count(unseen(child.id()), Praise.class) >= MAX_WAITING) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "%s has %d waiting already. Let them see those first."
              .formatted(child.nickname(), MAX_WAITING));
    }
    mongo.insert(new Praise(UUID.randomUUID().toString(), child.id(), signed, text,
        clock.instant(), null));
    return sent(grownUp, id);
  }

  /** What the child has not seen yet, oldest first. */
  @GetMapping("/play/praise")
  public List<WaitingPraise> waiting(@AuthenticationPrincipal final Player player) {
    return mongo.find(unseen(player.childId()).with(Sort.by("sentAt")), Praise.class).stream()
        .map(praise -> new WaitingPraise(praise.id(), praise.text(), praise.signed())).toList();
  }

  @PostMapping("/play/praise/{id}/seen")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void seen(@AuthenticationPrincipal final Player player, @PathVariable final String id) {
    final Instant now = clock.instant();
    mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("childId")
        .is(player.childId()).and("seenAt").is(null)), new Update().set("seenAt", now),
        Praise.class);
  }

  private static Query unseen(final String childId) {
    return Query.query(Criteria.where("childId").is(childId).and("seenAt").is(null));
  }
}
