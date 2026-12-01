package com.simonrowe.coparent.persistence;

import com.simonrowe.coparent.model.FamilyContact;
import java.util.List;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for the family's contacts. */
public interface FamilyContactRepository extends MongoRepository<FamilyContact, ObjectId> {

  List<FamilyContact> findByFamilyIdAndArchivedAtIsNull(ObjectId familyId);

  List<FamilyContact> findByFamilyIdAndArchivedAtIsNotNull(ObjectId familyId);

  Optional<FamilyContact> findByIdAndFamilyId(ObjectId id, ObjectId familyId);
}
