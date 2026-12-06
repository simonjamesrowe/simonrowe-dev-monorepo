package com.simonrowe.coparent.shared;

import java.util.Arrays;
import java.util.Optional;

/** The roles a family member can hold, by the value stored on their row. */
public enum FamilyRole {
  PRIMARY("primary"),
  CO_PARENT("co-parent"),
  VIEWER("viewer");

  private final String value;

  FamilyRole(final String value) {
    this.value = value;
  }

  /** The stored and wire value. */
  public String value() {
    return value;
  }

  /** The role a stored value names; empty for anything unknown, which grants nothing. */
  public static Optional<FamilyRole> of(final String value) {
    return Arrays.stream(values()).filter(role -> role.value.equals(value)).findFirst();
  }
}
