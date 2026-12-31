package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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

/** The other grown-ups the owner lets in, and what they say about the game. */
@Service
public class Helpers {

  private static final int MAX_HELPERS = 10;
  private static final int MAX_NAME = 40;
  private static final int MAX_FEEDBACK = 2000;
  private static final int FEEDBACK_SHOWN = 50;

  private final MongoTemplate mongo;
  private final HelperMailer mailer;
  private final Trials trials;
  private final Clock clock;

  public Helpers(final BrainwaveMongo mongo, final HelperMailer mailer, final Trials trials,
      final Clock clock) {
    this.mongo = mongo.template();
    this.mailer = mailer;
    this.trials = trials;
    this.clock = clock;
  }

  /**
   * A helper as the owner sees them.
   *
   * @param emailedOn the day they were last emailed, or null if that has never worked
   * @param seenOn the last day they opened these pages, or null
   */
  public record HelperView(String id, String name, String email, String emailedOn,
      String seenOn) {
  }

  /** What a helper said, and when. */
  public record FeedbackView(String name, String text, String day) {
  }

  /**
   * Somebody to let in.
   *
   * @param from how the owner signs the email
   */
  public record NewHelper(String name, String email, String from) {
  }

  List<HelperView> of(final String familyId) {
    return mongo.find(ofFamily(familyId).with(Sort.by("addedAt")), Helper.class).stream()
        .map(helper -> new HelperView(helper.id(), helper.name(), helper.email(),
            helper.emailedAt() == null ? null : day(helper.emailedAt()), helper.seenOn()))
        .toList();
  }

  List<FeedbackView> feedback(final String familyId) {
    return mongo.find(ofFamily(familyId).with(Sort.by(Sort.Direction.DESC, "at"))
        .limit(FEEDBACK_SHOWN), Feedback.class).stream()
        .map(said -> new FeedbackView(said.name(), said.text(), day(said.at()))).toList();
  }

  /** Lets somebody in straight away and emails them how to start. */
  void add(final String familyId, final NewHelper request) {
    final String name = name(request.name());
    final String from = name(request.from());
    final String email =
        BrainwaveFamilyService.address(request.email()).toLowerCase(Locale.ROOT);
    if (mongo.count(ofFamily(familyId), Helper.class) >= MAX_HELPERS) {
      throw BrainwaveFamilyService.bad("That is as many grown-ups as one family can have");
    }
    final Helper helper = new Helper(UUID.randomUUID().toString(), familyId, email, name,
        clock.instant(), null, null);
    try {
      mongo.insert(helper);
    } catch (DuplicateKeyException exception) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "Somebody with that address has already been added", exception);
    }
    mongo.updateFirst(WordLibrary.byId(familyId), new Update().set("ownerName", from),
        Family.class);
    // They are in whether or not this is sent: the owner sees that it was not, and can try again.
    send(helper);
  }

  /** Emails somebody again, for when the first one was lost. */
  void emailAgain(final String familyId, final String id) {
    if (!send(helper(familyId, id))) {
      throw new ResponseStatusException(HttpStatus.FAILED_DEPENDENCY,
          "The email could not be sent. Try again later.");
    }
  }

  private boolean send(final Helper helper) {
    final Family family = mongo.findById(helper.familyId(), Family.class);
    final String children = mongo.find(ofFamily(helper.familyId()).with(Sort.by("createdAt")),
        Child.class).stream().map(Child::nickname).collect(Collectors.joining(" and "));
    final boolean sent = mailer.welcome(helper, family, children);
    if (sent) {
      mongo.updateFirst(WordLibrary.byId(helper.id()),
          new Update().set("emailedAt", clock.instant()), Helper.class);
    }
    return sent;
  }

  /** Shuts somebody out at once, and out of any copy of the game they have open. */
  void remove(final String familyId, final String id) {
    final Helper helper = helper(familyId, id);
    ChildRecords.remove(mongo, helper.id(), clock.instant());
    trials.endAllOf(helper.id());
  }

  /** Keeps what a helper said and emails it to the owner. */
  void say(final GrownUp grownUp, final String text) {
    if (text == null || text.isBlank() || text.strip().length() > MAX_FEEDBACK) {
      throw BrainwaveFamilyService.bad("Write up to " + MAX_FEEDBACK + " letters");
    }
    final Family family = mongo.findById(grownUp.familyId(), Family.class);
    final String name = grownUp.owner() ? "You" : grownUp.name();
    mongo.insert(new Feedback(UUID.randomUUID().toString(), family.id(), name, text.strip(),
        clock.instant()));
    if (!grownUp.owner()) {
      mailer.feedback(grownUp, family, text.strip());
    }
  }

  private Helper helper(final String familyId, final String id) {
    final Helper helper = mongo.findById(id, Helper.class);
    if (helper == null || !helper.familyId().equals(familyId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such grown-up");
    }
    return helper;
  }

  private static Query ofFamily(final String familyId) {
    return Query.query(Criteria.where("familyId").is(familyId));
  }

  private static String day(final Instant at) {
    return at.atZone(SchoolDay.LONDON).toLocalDate().toString();
  }

  /** A name tidied up, or a refusal. */
  static String name(final String name) {
    final String cleaned = name == null ? "" : String.join(" ", name.strip().split("\\s+"));
    if (cleaned.isEmpty() || cleaned.length() > MAX_NAME) {
      throw BrainwaveFamilyService.bad("Give a name of up to " + MAX_NAME + " letters");
    }
    return cleaned;
  }
}
