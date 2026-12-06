package com.simonrowe.coparent.persistence;

import com.simonrowe.coparent.model.FamilyViewer;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for family viewers. */
public interface FamilyViewerRepository extends MongoRepository<FamilyViewer, ObjectId> {

  Optional<FamilyViewer> findByFamilyIdAndAuth0IdAndStatus(
      ObjectId familyId, String auth0Id, String status);

  List<FamilyViewer> findByAuth0IdAndStatus(String auth0Id, String status);

  Optional<FamilyViewer> findByFamilyIdAndEmail(ObjectId familyId, String email);

  Optional<FamilyViewer> findByIdAndFamilyId(ObjectId id, ObjectId familyId);

  List<FamilyViewer> findByFamilyIdAndStatusInOrderByCreatedAtAsc(
      ObjectId familyId, Collection<String> statuses);
}
