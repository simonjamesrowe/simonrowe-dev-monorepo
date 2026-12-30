package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Story.Status;
import com.simonrowe.brainwave.StoryQuestion.Ask;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where a grown-up can read any story, and overrule the check that let it in or kept it out. */
@RestController
@RequestMapping("/api/brainwave/family/stories")
public class StoryReviewController {

  private final StoryShelf shelf;
  private final BrainwaveFamilyService families;

  public StoryReviewController(final StoryShelf shelf, final BrainwaveFamilyService families) {
    this.shelf = shelf;
    this.families = families;
  }

  /** A story in the list. */
  public record Listed(String id, String band, String title, String about, String from,
      Status status) {

    static Listed of(final Story story) {
      return new Listed(story.id(), story.band(), story.title(), story.about(), story.from(),
          story.status());
    }
  }

  /** A question with its answer. */
  public record Checked(int number, String skill, Ask ask, String text, List<String> choices,
      List<String> answers, List<Integer> evidence, String because, boolean leftOut) {
  }

  /**
   * A story to read, with everything a child would ever be asked or told about it.
   *
   * @param note what the check said about it, or null
   */
  public record Whole(Listed story, String note, boolean verse, List<List<String>> paragraphs,
      List<Checked> questions) {

    static Whole of(final Story story) {
      return new Whole(Listed.of(story), story.note(), story.verse(), story.paragraphs(),
          story.questions().stream().map(each -> new Checked(each.number(), each.type().label(),
              each.ask(), each.text(), each.choices(), each.answers(), each.evidence(),
              each.because(), each.leftOut())).toList());
    }
  }

  /** What the grown-up decided. */
  public record Decision(Status status) {
  }

  /** Whether a question is taken out. */
  public record Taken(boolean leftOut) {
  }

  @GetMapping
  public List<Listed> stories(@AuthenticationPrincipal final Jwt jwt) {
    return shelf.all(families.childrenOf(jwt.getSubject())).stream().map(Listed::of).toList();
  }

  @GetMapping("/{id}")
  public Whole story(@PathVariable final String id) {
    return Whole.of(shelf.get(id));
  }

  @PutMapping("/{id}")
  public Whole decide(@PathVariable final String id, @RequestBody final Decision request) {
    if (request.status() == null || request.status() == Status.WAITING) {
      throw BrainwaveFamilyService.bad("Say what to do with the story");
    }
    return Whole.of(shelf.decide(id, request.status()));
  }

  @PutMapping("/{id}/questions/{number}")
  public Whole takeOut(@PathVariable final String id, @PathVariable final int number,
      @RequestBody final Taken request) {
    return Whole.of(shelf.leaveOut(id, number, request.leftOut()));
  }
}
