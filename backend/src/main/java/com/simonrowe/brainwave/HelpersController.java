package com.simonrowe.brainwave;

import com.simonrowe.brainwave.BrainwaveFamilyService.FamilyView;
import com.simonrowe.brainwave.Helpers.NewHelper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Letting other grown-ups in, and hearing back from them. */
@RestController
@RequestMapping("/api/brainwave/family")
public class HelpersController {

  private final Helpers helpers;
  private final BrainwaveFamilyService families;

  public HelpersController(final Helpers helpers, final BrainwaveFamilyService families) {
    this.helpers = helpers;
    this.families = families;
  }

  /** What somebody thinks of the game. */
  public record Said(String text) {
  }

  @OwnerOnly
  @PostMapping("/helpers")
  public FamilyView add(@RequestAttribute final GrownUp grownUp,
      @RequestBody final NewHelper request) {
    helpers.add(grownUp.familyId(), request);
    return families.view(grownUp);
  }

  @OwnerOnly
  @PostMapping("/helpers/{id}/email")
  public FamilyView emailAgain(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id) {
    helpers.emailAgain(grownUp.familyId(), id);
    return families.view(grownUp);
  }

  @OwnerOnly
  @DeleteMapping("/helpers/{id}")
  public FamilyView remove(@RequestAttribute final GrownUp grownUp,
      @PathVariable final String id) {
    helpers.remove(grownUp.familyId(), id);
    return families.view(grownUp);
  }

  @PostMapping("/feedback")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void say(@RequestAttribute final GrownUp grownUp, @RequestBody final Said request) {
    helpers.say(grownUp, request.text());
  }
}
