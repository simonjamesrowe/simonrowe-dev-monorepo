package com.simonrowe.coparent.concern;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.simonrowe.coparent.model.Concern;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.bson.types.ObjectId;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * HTTP contract for a parent's private concerns log. Every route needs
 * {@link FamilyPermission#CONCERNS}, which viewers never hold, and the service scopes every
 * read to the caller as author, so these routes cannot reach another parent's entries.
 */
@RestController
@RequestMapping("/api/coparent/families/{familyId}/concerns")
public class ConcernController {

  private static final JsonMapper JSON = JsonMapper.builder()
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
      .build();

  private final ConcernService service;

  public ConcernController(final ConcernService service) {
    this.service = service;
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @GetMapping
  List<ConcernResponse> list(@PathVariable final String familyId) {
    return service.list(CoparentIds.parse(familyId)).stream()
        .map(concern -> ConcernResponse.from(concern, false)).toList();
  }

  /** Writes an entry. {@code details} is the JSON of a {@link ConcernRequest}. */
  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  ConcernResponse create(
      @PathVariable final String familyId,
      @RequestPart("details") final String details,
      @RequestPart(name = "files", required = false) final List<MultipartFile> files) {
    final ConcernRequest request = parse(details);
    final List<ConcernUploads.Upload> uploads = files == null || files.isEmpty() ? List.of()
        : ConcernUploads.fromMultipart(files);
    return ConcernResponse.from(service.create(CoparentIds.parse(familyId), request.values(),
        uploads), true);
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @GetMapping("/{concernId}")
  ConcernResponse get(@PathVariable final String familyId,
      @PathVariable final String concernId) {
    return ConcernResponse.from(service.get(CoparentIds.parse(familyId),
        CoparentIds.parse(concernId)), true);
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @PutMapping("/{concernId}")
  ConcernResponse edit(
      @PathVariable final String familyId,
      @PathVariable final String concernId,
      @RequestBody final ConcernRequest request) {
    return ConcernResponse.from(service.edit(CoparentIds.parse(familyId),
        CoparentIds.parse(concernId), requireVersion(request.version()), request.values()),
        true);
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @DeleteMapping("/{concernId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(
      @PathVariable final String familyId,
      @PathVariable final String concernId,
      @RequestParam(required = false) final Long version) {
    service.delete(CoparentIds.parse(familyId), CoparentIds.parse(concernId),
        requireVersion(version));
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @PostMapping(path = "/{concernId}/evidence", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ConcernResponse addEvidence(
      @PathVariable final String familyId,
      @PathVariable final String concernId,
      @RequestParam(required = false) final Long version,
      @RequestPart(name = "files", required = false) final List<MultipartFile> files) {
    return ConcernResponse.from(service.addEvidence(CoparentIds.parse(familyId),
        CoparentIds.parse(concernId), requireVersion(version),
        ConcernUploads.fromMultipart(files)), true);
  }

  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @DeleteMapping("/{concernId}/evidence/{evidenceId}")
  ConcernResponse removeEvidence(
      @PathVariable final String familyId,
      @PathVariable final String concernId,
      @PathVariable final String evidenceId,
      @RequestParam(required = false) final Long version) {
    return ConcernResponse.from(service.removeEvidence(CoparentIds.parse(familyId),
        CoparentIds.parse(concernId), requireVersion(version), CoparentIds.parse(evidenceId)),
        true);
  }

  /**
   * Serves a file inline, or as an attachment with {@code ?download=true}, with the same
   * headers as document files: {@code nosniff} and a sandboxing CSP so the bytes are only ever
   * the type proven on upload, and never cached.
   */
  @RequiresFamilyPermission(FamilyPermission.CONCERNS)
  @GetMapping("/{concernId}/evidence/{evidenceId}")
  ResponseEntity<byte[]> evidence(
      @PathVariable final String familyId,
      @PathVariable final String concernId,
      @PathVariable final String evidenceId,
      @RequestParam(defaultValue = "false") final boolean download,
      final HttpServletResponse response) {
    final ConcernService.StoredEvidence stored = service.readEvidence(
        CoparentIds.parse(familyId), CoparentIds.parse(concernId),
        CoparentIds.parse(evidenceId));
    final ContentDisposition disposition = (download
        ? ContentDisposition.attachment() : ContentDisposition.inline())
        .filename(stored.evidence().fileName(), StandardCharsets.UTF_8)
        .build();
    response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(stored.evidence().mimeType()))
        .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
        .header("X-Content-Type-Options", "nosniff")
        .header("Content-Security-Policy", "sandbox")
        .body(stored.bytes());
  }

  private static ConcernRequest parse(final String json) {
    if (json == null || json.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say what happened");
    }
    try {
      return JSON.readValue(json, ConcernRequest.class);
    } catch (JacksonException malformed) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "The entry could not be read");
    }
  }

  private static long requireVersion(final Long version) {
    if (version == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "The version of the entry you are changing is required");
    }
    return version;
  }

  // ---- wire types --------------------------------------------------------------------------

  /** What a parent writes; {@code version} is required on edit only. */
  public record ConcernRequest(
      LocalDate occurredOn,
      String occurredTime,
      Boolean timeApproximate,
      List<String> childIds,
      String category,
      String custodyParentId,
      String source,
      String title,
      String whatHappened,
      String childWords,
      String actionTaken,
      Long version
  ) {
    ConcernService.ConcernValues values() {
      final List<ObjectId> children = childIds == null ? List.of()
          : childIds.stream().filter(java.util.Objects::nonNull).map(CoparentIds::parse)
              .toList();
      return new ConcernService.ConcernValues(occurredOn, occurredTime,
          Boolean.TRUE.equals(timeApproximate), children, category,
          custodyParentId == null || custodyParentId.isBlank() ? null
              : CoparentIds.parse(custodyParentId),
          source, title, whatHappened, childWords, actionTaken);
    }
  }

  /** The words of an entry on the wire. */
  public record ContentResponse(
      LocalDate occurredOn,
      String occurredTime,
      boolean timeApproximate,
      List<String> childIds,
      String category,
      String custodyParentId,
      String source,
      String title,
      String whatHappened,
      String childWords,
      String actionTaken
  ) {
    static ContentResponse from(final Concern.Content content) {
      return new ContentResponse(content.occurredOn(), content.occurredTime(),
          content.timeApproximate(), content.childIds().stream().map(ObjectId::toHexString)
              .toList(), content.category(), hex(content.custodyParentId()), content.source(),
          content.title(), content.whatHappened(), content.childWords(), content.actionTaken());
    }
  }

  /** A file on the wire. Removed files are listed, marked, and cannot be opened. */
  public record EvidenceResponse(
      String id,
      String fileName,
      String mimeType,
      long size,
      String sha256,
      Instant uploadedAt,
      Instant removedAt
  ) {
    static EvidenceResponse from(final Concern.Evidence evidence) {
      return new EvidenceResponse(evidence.id().toHexString(), evidence.fileName(),
          evidence.mimeType(), evidence.size(), evidence.sha256(), evidence.uploadedAt(),
          evidence.removedAt());
    }
  }

  /** Earlier words, and when they were replaced. */
  public record RevisionResponse(Instant replacedAt, ContentResponse content) {
  }

  /**
   * An entry on the wire. {@code revisions} is present only for a single entry; the list
   * carries {@code revisionCount} so it can say "edited" without the words.
   */
  public record ConcernResponse(
      String id,
      ContentResponse content,
      List<EvidenceResponse> evidence,
      int revisionCount,
      @JsonInclude(JsonInclude.Include.NON_NULL) List<RevisionResponse> revisions,
      Instant recordedAt,
      Instant updatedAt,
      long version
  ) {
    static ConcernResponse from(final Concern concern, final boolean withRevisions) {
      return new ConcernResponse(concern.id().toHexString(),
          ContentResponse.from(concern.content()),
          concern.evidence().stream().map(EvidenceResponse::from).toList(),
          concern.revisions().size(),
          withRevisions ? concern.revisions().stream()
              .map(revision -> new RevisionResponse(revision.replacedAt(),
                  ContentResponse.from(revision.content()))).toList() : null,
          concern.recordedAt(), concern.updatedAt(), concern.version());
    }
  }

  private static String hex(final ObjectId id) {
    return id == null ? null : id.toHexString();
  }
}
