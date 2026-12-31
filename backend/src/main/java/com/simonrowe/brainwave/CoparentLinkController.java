package com.simonrowe.brainwave;

import com.simonrowe.brainwave.CoparentLinks.Links;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where the owner says which child in CoParent each child here is. */
@RestController
@RequestMapping("/api/brainwave/family")
public class CoparentLinkController {

  private final CoparentLinks links;

  public CoparentLinkController(final CoparentLinks links) {
    this.links = links;
  }

  /** The child in CoParent, or null to unlink. */
  public record NewLink(String coparentChildId) {
  }

  @OwnerOnly
  @GetMapping("/coparent")
  public Links links(@RequestAttribute final GrownUp grownUp) {
    return links.of(grownUp.familyId());
  }

  @OwnerOnly
  @PutMapping("/children/{id}/coparent")
  public Links link(@RequestAttribute final GrownUp grownUp, @PathVariable final String id,
      @RequestBody final NewLink request) {
    return links.link(grownUp.familyId(), id, request.coparentChildId());
  }
}
