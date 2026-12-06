package com.simonrowe.coparent.persistence;

import com.simonrowe.coparent.model.CalendarEvent;
import java.util.List;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for active family calendar events. */
public interface EventRepository extends MongoRepository<CalendarEvent, ObjectId> {
  List<CalendarEvent> findByFamilyIdAndDeletedAtIsNullOrderByStartDateAsc(ObjectId familyId);

  /** Events whose {@code parentsOnly} is not {@code hidden}; {@code $ne} matches a missing one. */
  List<CalendarEvent> findByFamilyIdAndDeletedAtIsNullAndParentsOnlyNotOrderByStartDateAsc(
      ObjectId familyId, Boolean hidden);

  Optional<CalendarEvent> findByIdAndFamilyIdAndDeletedAtIsNull(ObjectId id, ObjectId familyId);

  Optional<CalendarEvent> findByAssistantActionId(ObjectId assistantActionId);
}
