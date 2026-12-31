package com.simonrowe.brainwave;

/**
 * Who is using the grown-ups' pages, worked out from their sign-in by {@link GrownUps}. Handlers
 * take it as a request attribute, so none of them can act for a family the check did not find.
 *
 * @param id the helper's id, or {@link #OWNER}
 * @param name the helper's name, or null for the owner
 * @param email the helper's address, or null for the owner
 */
public record GrownUp(String familyId, String id, String name, String email) {

  static final String ATTRIBUTE = "grownUp";
  private static final String OWNER = "owner";

  static GrownUp ofOwner(final Family family) {
    return new GrownUp(family.id(), OWNER, null, null);
  }

  static GrownUp ofHelper(final Helper helper) {
    return new GrownUp(helper.familyId(), helper.id(), helper.name(), helper.email());
  }

  boolean owner() {
    return id.equals(OWNER);
  }
}
