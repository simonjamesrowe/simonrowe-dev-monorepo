package com.simonrowe.brainwave;

import com.simonrowe.brainwave.MathsService.Answered;
import com.simonrowe.brainwave.MathsService.Overview;
import com.simonrowe.brainwave.MathsService.RoundView;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The maths half of what a child's laptop can call. The child comes from the session. */
@RestController
@RequestMapping("/api/brainwave/play/maths")
public class MathsController {

  private final MathsService maths;

  public MathsController(final MathsService maths) {
    this.maths = maths;
  }

  /** A round to start: of one skill, or of a mixture when none is named. */
  public record NewRound(Round.Kind kind, String skill) {
  }

  /** What was typed, or {@code showMe} to be shown how it is done instead. */
  public record Answer(String roundId, int position, int go, String typed, boolean showMe) {
  }

  @GetMapping
  public Overview overview(@AuthenticationPrincipal final Player player) {
    return maths.overview(player);
  }

  @PostMapping("/rounds")
  public RoundView start(@AuthenticationPrincipal final Player player,
      @RequestBody final NewRound request) {
    return maths.start(player, request.kind() == null ? Round.Kind.PRACTICE : request.kind(),
        request.skill());
  }

  /** The round being played, or 204 when there is none. */
  @GetMapping("/rounds/current")
  public ResponseEntity<RoundView> current(@AuthenticationPrincipal final Player player) {
    final RoundView view = maths.current(player);
    return view == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(view);
  }

  @PostMapping("/answers")
  public Answered answer(@AuthenticationPrincipal final Player player,
      @RequestBody final Answer request) {
    // Nothing typed is not the same as asking to be shown, which gives the question up.
    final String typed = request.typed() == null ? "" : request.typed();
    return maths.answer(player, request.roundId(), request.position(), request.go(),
        request.showMe() ? null : typed);
  }
}
