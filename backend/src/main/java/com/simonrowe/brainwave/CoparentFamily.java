package com.simonrowe.brainwave;

import java.util.List;

/**
 * What the game asks CoParent. CoParent answers it, so the game never reads CoParent's records
 * itself and depends on nothing there.
 */
public interface CoparentFamily {

  /** A child in CoParent, by the name their parents gave there. */
  record Choice(String id, String name) {
  }

  /**
   * The children somebody is a parent of in CoParent. Someone who only views a family is not
   * offered its children, because showing a child's progress there is for a parent to decide.
   *
   * @param subject who they are signed in as
   * @param email their verified address, for a parent who signs in to CoParent another way, or
   *     null
   */
  List<Choice> parentedBy(String subject, String email);

  /** Somebody else in the family, and the address they use for CoParent. */
  record Person(String name, String email) {
  }

  /**
   * Everybody else who has joined a family that somebody is a parent of. A viewer of a family is
   * told nobody's address, as in CoParent itself.
   */
  List<Person> peopleWith(String subject, String email);
}
