package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Every story the game holds: which suit which child, and what a grown-up has said of each. */
@Service
public class StoryShelf {

  /** Below this many weeks of new stories, a grown-up is asked to read some more. */
  static final int LOW_WEEKS = 3;

  private final MongoTemplate mongo;

  public StoryShelf(final BrainwaveMongo mongo) {
    this.mongo = mongo.template();
  }

  Story get(final String id) {
    final Story story = mongo.findById(id, Story.class);
    if (story == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such story");
    }
    return story;
  }

  static Query approvedFor(final Child child) {
    return Query.query(Criteria.where("status").is(Status.APPROVED)
        .and("band").in(WordLibrary.bands(child)));
  }

  /** The stories a child can be offered, without their text, in the order to offer them. */
  List<Story> forChild(final Child child) {
    final List<String> bands = WordLibrary.bands(child);
    final Query query = approvedFor(child);
    query.fields().exclude("paragraphs");
    return mongo.find(query, Story.class).stream()
        .sorted(Comparator.<Story>comparingInt(story -> bands.indexOf(story.band()))
            .thenComparingInt(Story::position).thenComparing(Story::id)).toList();
  }

  /** A child's first goes at everything they have read, oldest first. */
  List<ReadingAttempt> firstGoes(final String childId) {
    return mongo.find(Query.query(Criteria.where("childId").is(childId).and("go").is(1))
        .with(Sort.by("at")), ReadingAttempt.class);
  }

  /** How many weeks of new stories are left for a child. */
  int weeksLeft(final Child child) {
    final Set<String> read = new HashSet<>();
    firstGoes(child.id()).forEach(go -> read.add(go.storyId()));
    return (int) forChild(child).stream().filter(story -> !read.contains(story.id())).count()
        / StoryPlanner.NEW_A_WEEK;
  }

  /**
   * Every story without its text: the ones for the children's own years first, taking turns
   * between the years so that approving them in order keeps every child supplied.
   */
  List<Story> all(final List<Child> children) {
    final Set<String> bands = new HashSet<>();
    children.forEach(child -> bands.add(child.band()));
    final Query query = new Query();
    query.fields().exclude("paragraphs");
    return mongo.find(query, Story.class).stream()
        .sorted(Comparator.<Story>comparingInt(story -> bands.contains(story.band()) ? 0 : 1)
            .thenComparingInt(Story::position)
            .thenComparing(Story::band, Comparator.reverseOrder())).toList();
  }

  long waitingFor(final Child child) {
    return mongo.count(Query.query(Criteria.where("status").is(Status.WAITING)
        .and("band").is(child.band())), Story.class);
  }

  Story decide(final String id, final Status status) {
    mongo.updateFirst(WordLibrary.byId(get(id).id()),
        new Update().set("status", status).set("failures", 0), Story.class);
    return get(id);
  }

  /** Takes one question out of a story, or puts it back. */
  Story leaveOut(final String id, final int number, final boolean leftOut) {
    final Story story = get(id);
    final long kept = story.asked().stream()
        .filter(question -> question.number() != number).count();
    if (leftOut && kept < StoryPlanner.ASKED) {
      throw BrainwaveFamilyService.bad("Too few questions would be left. Leave the story out.");
    }
    final Query question = Query.query(Criteria.where("_id").is(id)
        .and("questions.number").is(number));
    if (mongo.updateFirst(question, new Update().set("questions.$.leftOut", leftOut),
        Story.class).getMatchedCount() == 0) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such question");
    }
    return get(id);
  }
}
