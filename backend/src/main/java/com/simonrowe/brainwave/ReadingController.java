package com.simonrowe.brainwave;

import com.simonrowe.brainwave.ReadingService.Answered;
import com.simonrowe.brainwave.ReadingService.Overview;
import com.simonrowe.brainwave.ReadingService.RoundView;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The reading part of what a child's laptop can call. The child comes from the session. */
@RestController
@RequestMapping("/api/brainwave/play/reading")
public class ReadingController {

  private final ReadingService reading;

  public ReadingController(final ReadingService reading) {
    this.reading = reading;
  }

  /** The story to open, or none for the one to read next. */
  public record NewRound(String story) {
  }

  /**
   * A choice, a word, or a sentence's number, or {@code showMe} to be shown the answer instead.
   */
  public record Answer(String roundId, int position, int go, String typed, boolean showMe) {
  }

  @GetMapping
  public Overview overview(@AuthenticationPrincipal final Player player) {
    return reading.overview(player);
  }

  @PostMapping("/rounds")
  public RoundView start(@AuthenticationPrincipal final Player player,
      @RequestBody final NewRound request) {
    return reading.start(player, request.story());
  }

  /** The story being read, or 204 when there is none. */
  @GetMapping("/rounds/current")
  public ResponseEntity<RoundView> current(@AuthenticationPrincipal final Player player) {
    final RoundView view = reading.current(player);
    return view == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(view);
  }

  @PostMapping("/answers")
  public Answered answer(@AuthenticationPrincipal final Player player,
      @RequestBody final Answer request) {
    final String typed = request.typed() == null ? "" : request.typed();
    return reading.answer(player, request.roundId(), request.position(), request.go(),
        request.showMe() ? null : typed);
  }
}
