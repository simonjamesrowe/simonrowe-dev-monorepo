package com.simonrowe.coparent.contact;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.simonrowe.coparent.model.ContactKind;
import com.simonrowe.coparent.model.ContactMethod;
import com.simonrowe.coparent.model.FamilyContact;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import java.time.Instant;
import java.util.List;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** HTTP contract for the family's contacts (spec 058). */
@RestController
@RequestMapping("/api/coparent/families/{familyId}/contacts")
public class FamilyContactController {

  private final FamilyContactService service;

  public FamilyContactController(final FamilyContactService service) {
    this.service = service;
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_READ)
  @GetMapping
  List<ContactResponse> list(
      @PathVariable final String familyId,
      @RequestParam(defaultValue = "false") final boolean archived) {
    return service.list(CoparentIds.parse(familyId), archived).stream()
        .map(ContactResponse::from).toList();
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_EDIT)
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  ContactResponse create(
      @PathVariable final String familyId,
      @RequestBody final ContactRequest request) {
    return ContactResponse.from(service.create(CoparentIds.parse(familyId), request.values()));
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_READ)
  @GetMapping("/{contactId}")
  ContactResponse get(
      @PathVariable final String familyId,
      @PathVariable final String contactId) {
    final FamilyContactService.Detail detail = service.get(CoparentIds.parse(familyId),
        CoparentIds.parse(contactId));
    return ContactResponse.from(detail.contact(), detail.history());
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_EDIT)
  @PutMapping("/{contactId}")
  ContactResponse edit(
      @PathVariable final String familyId,
      @PathVariable final String contactId,
      @RequestBody final ContactRequest request) {
    return ContactResponse.from(service.edit(CoparentIds.parse(familyId),
        CoparentIds.parse(contactId), requireVersion(request.version()), request.values()));
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_EDIT)
  @PostMapping("/{contactId}/archive")
  ContactResponse archive(
      @PathVariable final String familyId,
      @PathVariable final String contactId,
      @RequestBody final VersionOnly request) {
    return ContactResponse.from(service.archive(CoparentIds.parse(familyId),
        CoparentIds.parse(contactId), requireVersion(request.version())));
  }

  @RequiresFamilyPermission(FamilyPermission.CONTACTS_EDIT)
  @PostMapping("/{contactId}/restore")
  ContactResponse restore(
      @PathVariable final String familyId,
      @PathVariable final String contactId,
      @RequestBody final VersionOnly request) {
    return ContactResponse.from(service.restore(CoparentIds.parse(familyId),
        CoparentIds.parse(contactId), requireVersion(request.version())));
  }

  private static long requireVersion(final Long version) {
    if (version == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "The version of the contact you are changing is required");
    }
    return version;
  }

  // ---- wire types --------------------------------------------------------------------------

  /** What a parent sets on create and edit; {@code version} is required on edit only. */
  public record ContactRequest(
      List<String> childIds,
      ContactKind kind,
      String name,
      String organisation,
      String role,
      List<MethodWire> phones,
      List<MethodWire> emails,
      String address,
      String website,
      String note,
      Long version
  ) {
    FamilyContactService.ContactValues values() {
      final List<ObjectId> ids = childIds == null ? List.of()
          : childIds.stream().map(CoparentIds::parse).toList();
      return new FamilyContactService.ContactValues(ids, kind, name, organisation, role,
          methods(phones), methods(emails), address, website, note);
    }

    private static List<ContactMethod> methods(final List<MethodWire> wire) {
      return wire == null ? List.of() : wire.stream()
          .filter(java.util.Objects::nonNull)
          .map(method -> new ContactMethod(method.label(), method.value())).toList();
    }
  }

  /** One phone number or email address on the wire. */
  public record MethodWire(String label, String value) {
    static MethodWire from(final ContactMethod method) {
      return new MethodWire(method.label(), method.value());
    }
  }

  /** Just the version of the contact being changed. */
  public record VersionOnly(Long version) {
  }

  /** A contact on the wire. {@code history} is present only for a single contact. */
  public record ContactResponse(
      String id,
      String familyId,
      List<String> childIds,
      ContactKind kind,
      String name,
      String organisation,
      String role,
      List<MethodWire> phones,
      List<MethodWire> emails,
      String address,
      String website,
      String note,
      Instant archivedAt,
      String archivedBy,
      String createdBy,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @JsonInclude(JsonInclude.Include.NON_NULL) List<HistoryResponse> history
  ) {
    static ContactResponse from(final FamilyContact contact) {
      return from(contact, null);
    }

    static ContactResponse from(final FamilyContact contact,
        final List<FamilyContactService.HistoryItem> history) {
      return new ContactResponse(hex(contact.id()), hex(contact.familyId()),
          contact.childIds().stream().map(FamilyContactController::hex).toList(), contact.kind(),
          contact.name(), contact.organisation(), contact.role(),
          contact.phones().stream().map(MethodWire::from).toList(),
          contact.emails().stream().map(MethodWire::from).toList(), contact.address(),
          contact.website(), contact.note(), contact.archivedAt(), hex(contact.archivedBy()),
          hex(contact.createdBy()), contact.createdAt(), contact.updatedAt(), contact.version(),
          history == null ? null : history.stream().map(item -> new HistoryResponse(
              item.action(), hex(item.parentId()), item.at())).toList());
    }
  }

  /** One line of history. */
  public record HistoryResponse(String action, String parentId, Instant at) {
  }

  private static String hex(final ObjectId id) {
    return id == null ? null : id.toHexString();
  }
}
