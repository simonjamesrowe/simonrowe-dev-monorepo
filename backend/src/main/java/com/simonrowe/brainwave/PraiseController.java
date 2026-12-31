package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Praises.SentPraise;
import com.simonrowe.brainwave.Praises.WaitingPraise;
import java.util.List;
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

/** Telling a child well done from the grown-ups' pages, and showing it to them. */
@RestController
@RequestMapping("/api/brainwave")
public class PraiseController {

  private final Praises praises;
  private final BrainwaveFamilyService families;

  public PraiseController(final Praises praises, final BrainwaveFamilyService families) {
    this.praises = praises;
    this.families = families;
  }

  /** What to say, and how to sign it. */
  public record NewPraise(String text, String signed) {
  }

  /** The last few, from every grown-up, newest first. */
  @GetMapping("/family/children/{id}/praise")
  public List<SentPraise> sent(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id) {
    return praises.sent(families.child(grownUp.familyId(), id));
  }

  @PostMapping("/family/children/{id}/praise")
  public List<SentPraise> send(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id, @RequestBody final NewPraise request) {
    return praises.send(families.child(grownUp.familyId(), id), request.text(), request.signed());
  }

  /** What the child has not seen yet, oldest first. */
  @GetMapping("/play/praise")
  public List<WaitingPraise> waiting(@AuthenticationPrincipal final Player player) {
    return praises.waiting(player.childId());
  }

  @PostMapping("/play/praise/{id}/seen")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void seen(@AuthenticationPrincipal final Player player, @PathVariable final String id) {
    praises.seen(player.childId(), id);
  }
}
