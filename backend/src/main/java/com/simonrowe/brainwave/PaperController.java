package com.simonrowe.brainwave;

import com.simonrowe.brainwave.PaperService.Overview;
import com.simonrowe.brainwave.PaperService.PaperView;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Practice papers on a child's laptop. The child comes from the session, never the URL. */
@RestController
@RequestMapping("/api/brainwave/play/papers")
public class PaperController {

  private final PaperService papers;

  public PaperController(final PaperService papers) {
    this.papers = papers;
  }

  /** A paper to sit, short or as long as the real one. */
  public record NewPaper(Paper.Kind kind, boolean full) {
  }

  /** What has been put for one question so far. */
  public record Answer(int position, String typed) {
  }

  @GetMapping
  public Overview overview(@AuthenticationPrincipal final Player player) {
    return papers.overview(player);
  }

  @PostMapping
  public PaperView start(@AuthenticationPrincipal final Player player,
      @RequestBody final NewPaper request) {
    return papers.start(player, request.kind(), request.full());
  }

  /** The paper being sat, or 204 when there is none. */
  @GetMapping("/current")
  public ResponseEntity<PaperView> current(@AuthenticationPrincipal final Player player) {
    final PaperView view = papers.current(player);
    return view == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(view);
  }

  @GetMapping("/{id}")
  public PaperView past(@AuthenticationPrincipal final Player player,
      @PathVariable final String id) {
    return papers.past(player, id);
  }

  @PutMapping("/{id}/answers")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void answer(@AuthenticationPrincipal final Player player, @PathVariable final String id,
      @RequestBody final Answer request) {
    papers.answer(player, id, request.position(), request.typed());
  }

  @PostMapping("/{id}/finish")
  public PaperView finish(@AuthenticationPrincipal final Player player,
      @PathVariable final String id) {
    return papers.finish(player, id);
  }
}
