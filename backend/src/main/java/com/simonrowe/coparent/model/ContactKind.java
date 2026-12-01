package com.simonrowe.coparent.model;

/**
 * What kind of contact a family keeps (spec 058). Fixed, like the document sections: the
 * Contacts page groups by these, in this order, so the declaration order is the page's order.
 */
public enum ContactKind {
  /** The school office, a class teacher, the head. Labelled "School". */
  SCHOOL,
  /** GP, dentist, optician, health visitor. */
  HEALTH,
  /** Football club, swimming, music lessons. Labelled "Clubs and activities". */
  ACTIVITY,
  /** Childminder, nursery, after-school club, babysitter. */
  CHILDCARE,
  /** A tutor. */
  TUTORING,
  /** Grandparents, friends' parents. Labelled "Family and friends". */
  FAMILY,
  /** Anyone else. */
  OTHER
}
