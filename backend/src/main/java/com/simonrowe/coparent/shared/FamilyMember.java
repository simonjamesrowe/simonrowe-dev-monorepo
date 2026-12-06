package com.simonrowe.coparent.shared;

import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Parent;
import java.util.Collections;
import java.util.Set;
import org.bson.types.ObjectId;

/** The caller's membership of one family, and what it allows. */
public sealed interface FamilyMember permits FamilyMember.ParentMember, FamilyMember.ViewerMember {

  /** The member row's id: a parent id or a viewer id. */
  ObjectId id();

  ObjectId familyId();

  FamilyRole role();

  /** What this member may do. Unmodifiable. */
  Set<FamilyPermission> permissions();

  /** Whether this member holds {@code permission}. */
  default boolean can(final FamilyPermission permission) {
    return permissions().contains(permission);
  }

  /** A parent of the family. */
  record ParentMember(Parent parent, Set<FamilyPermission> permissions) implements FamilyMember {

    public ParentMember(final Parent parent) {
      this(parent, Collections.unmodifiableSet(FamilyGrants.forParentRole(parent.role())));
    }

    @Override
    public ObjectId id() {
      return parent.id();
    }

    @Override
    public ObjectId familyId() {
      return parent.familyId();
    }

    @Override
    public FamilyRole role() {
      return FamilyRole.of(parent.role()).orElse(FamilyRole.CO_PARENT);
    }
  }

  /** Someone a parent invited to view the family. */
  record ViewerMember(FamilyViewer viewer, Set<FamilyPermission> permissions)
      implements FamilyMember {

    public ViewerMember(final FamilyViewer viewer) {
      this(viewer, Collections.unmodifiableSet(FamilyGrants.forViewer(viewer.grants())));
    }

    @Override
    public ObjectId id() {
      return viewer.id();
    }

    @Override
    public ObjectId familyId() {
      return viewer.familyId();
    }

    @Override
    public FamilyRole role() {
      return FamilyRole.VIEWER;
    }
  }
}
