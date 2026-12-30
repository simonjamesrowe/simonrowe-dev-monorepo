package com.simonrowe.brainwave;

import com.simonrowe.brainwave.SkillGame.Answered;
import com.simonrowe.brainwave.SkillGame.Overview;
import com.simonrowe.brainwave.SkillGame.RoundView;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Maths and grammar on a child's laptop. The child comes from the session, never the URL. */
@RestController
@RequestMapping("/api/brainwave/play/{course:maths|grammar}")
public class SkillController {

  private final MathsGame maths;
  private final GrammarGame grammar;

  public SkillController(final MathsGame maths, final GrammarGame grammar) {
    this.maths = maths;
    this.grammar = grammar;
  }

  private SkillGame game(final String course) {
    return course.equals(Course.GRAMMAR.key()) ? grammar : maths;
  }

  /** A round to start: of one skill, or of a mixture when none is named. */
  public record NewRound(Round.Kind kind, String skill) {
  }

  /** What was typed, or {@code showMe} to be shown how it is done instead. */
  public record Answer(String roundId, int position, int go, String typed, boolean showMe) {
  }

  @GetMapping
  public Overview overview(@PathVariable final String course,
      @AuthenticationPrincipal final Player player) {
    return game(course).overview(player);
  }

  @PostMapping("/rounds")
  public RoundView start(@PathVariable final String course,
      @AuthenticationPrincipal final Player player,
      @RequestBody final NewRound request) {
    return game(course).start(player, request.kind() == null ? Round.Kind.PRACTICE : request.kind(),
        request.skill());
  }

  /** The round being played, or 204 when there is none. */
  @GetMapping("/rounds/current")
  public ResponseEntity<RoundView> current(@PathVariable final String course,
      @AuthenticationPrincipal final Player player) {
    final RoundView view = game(course).current(player);
    return view == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(view);
  }

  @PostMapping("/answers")
  public Answered answer(@PathVariable final String course,
      @AuthenticationPrincipal final Player player,
      @RequestBody final Answer request) {
    // Nothing typed is not the same as asking to be shown, which gives the question up.
    final String typed = request.typed() == null ? "" : request.typed();
    return game(course).answer(player, request.roundId(), request.position(), request.go(),
        request.showMe() ? null : typed);
  }
}
