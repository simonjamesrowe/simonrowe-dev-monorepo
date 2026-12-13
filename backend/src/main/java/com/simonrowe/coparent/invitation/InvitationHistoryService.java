package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.model.AuditRecord;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.persistence.AuditRepository;
import com.simonrowe.coparent.persistence.CoparentAuditService;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Everything that has happened to one invitation, read from the audit rows the invitation
 * lifecycle already writes: each send and whether it really went out, each copied link, each
 * time the link was opened, and the end (accepted or cancelled). For the parent who sent it, so
 * they can see, and show, how many times someone has been asked to join.
 */
@Service
public class InvitationHistoryService {

  /** The audit-row key holding a send's {@link InvitationMailer.Delivery#value()}. */
  static final String DELIVERY = "delivery";

  /**
   * When CoParent email was switched on in production. Send rows written before the delivery
   * outcome was recorded carry no {@link #DELIVERY}; the ones before this instant are known not
   * to have been emailed (the Pi's {@code .env} had no {@code COPARENT_EMAIL_ENABLED} line), and
   * the ones after are taken as sent, since no delivery failure was logged in that time.
   *
   * <p>A fixed date rather than rewriting those audit rows, which are append-only: the rule is
   * applied when the history is read, and every answer it gives is flagged {@code inferred}. It
   * is a fact about production, so a local stack with email off shows its older sends as "sent";
   * that is the accepted cost, and it affects only rows written before this change.
   */
  static final Instant EMAIL_SWITCHED_ON = Instant.parse("2026-11-20T08:42:00Z");

  /** Opening the link is recorded at most once an hour per invitation. */
  static final Duration OPENED_EVERY = Duration.ofHours(1);

  /** Who an "opened" row names: nobody is signed in on the invitation page. */
  static final String OPENED_BY = "invitation-link";

  static final String SENT = InvitationMailer.Delivery.SENT.value();
  static final String NOT_SENT = InvitationMailer.Delivery.DISABLED.value();
  static final String FAILED = InvitationMailer.Delivery.FAILED.value();

  private static final String ENTITY = "invitation";
  private static final String OPENED = "opened";
  private static final Set<String> SENDS = Set.of("create", "resend", "change-email");

  private final InvitationRepository invitations;
  private final AuditRepository auditRecords;
  private final CoparentAuditService audits;
  private final CoparentAccessPolicy access;
  private final Clock clock;

  @Autowired
  public InvitationHistoryService(
      final InvitationRepository invitations,
      final AuditRepository auditRecords,
      final CoparentAuditService audits,
      final CoparentAccessPolicy access) {
    this(invitations, auditRecords, audits, access, Clock.systemUTC());
  }

  InvitationHistoryService(
      final InvitationRepository invitations,
      final AuditRepository auditRecords,
      final CoparentAuditService audits,
      final CoparentAccessPolicy access,
      final Clock clock) {
    this.invitations = invitations;
    this.auditRecords = auditRecords;
    this.audits = audits;
    this.access = access;
    this.clock = clock;
  }

  /**
   * The invitation's history, for whoever may resend it (the primary parent for a co-parent's
   * invitation, either parent for a viewer's). Nobody else, the invitee included, sees it.
   */
  public History history(final ObjectId invitationId) {
    final Invitation invitation = invitations.findById(invitationId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Invitation not found"));
    access.requireParent(invitation.familyId(),
        InvitationService.permissionToInvite(invitation.role()));
    return build(invitation, auditRecords.findByFamilyIdAndEntityTypeAndEntityIdOrderByTimestampAsc(
        invitation.familyId(), ENTITY, invitation.id().toHexString()));
  }

  /**
   * Records that someone opened the invitation link, at most once an hour. Stores no address,
   * browser or person: only that the page was opened, and when.
   */
  void recordOpened(final Invitation invitation) {
    final Instant since = clock.instant().minus(OPENED_EVERY);
    if (auditRecords.existsByEntityTypeAndEntityIdAndActionAndTimestampAfter(
        ENTITY, invitation.id().toHexString(), OPENED, since)) {
      return;
    }
    audits.recordUnattributed(invitation.familyId(), ENTITY, invitation.id(), OPENED, OPENED_BY,
        Map.of());
  }

  static History build(final Invitation invitation, final List<AuditRecord> records) {
    final List<Entry> entries = new ArrayList<>();
    String address = null;
    int sends = 0;
    int emailed = 0;
    int notEmailed = 0;
    int failed = 0;
    int copied = 0;
    int opened = 0;
    Instant firstSent = null;
    Instant lastEmailed = null;
    Instant lastOpened = null;
    boolean accepted = false;
    for (final AuditRecord record : records) {
      if ("accept".equals(record.action())) {
        // An accept retried by the browser writes a second row; joining happens once.
        if (accepted) {
          continue;
        }
        accepted = true;
      }
      final Map<String, Object> changes = record.changes();
      final String previous = text(changes.get("previousEmail"));
      final String email = text(changes.get("email"));
      if (email != null) {
        address = email;
      }
      String delivery = null;
      boolean inferred = false;
      if (SENDS.contains(record.action())) {
        sends++;
        firstSent = firstSent == null ? record.timestamp() : firstSent;
        delivery = text(changes.get(DELIVERY));
        if (delivery == null) {
          inferred = true;
          delivery = record.timestamp().isBefore(EMAIL_SWITCHED_ON) ? NOT_SENT : SENT;
        }
        if (SENT.equals(delivery)) {
          emailed++;
          lastEmailed = record.timestamp();
        } else if (FAILED.equals(delivery)) {
          failed++;
        } else {
          notEmailed++;
        }
      } else if ("copy-link".equals(record.action())) {
        copied++;
      } else if (OPENED.equals(record.action())) {
        opened++;
        lastOpened = record.timestamp();
      }
      entries.add(new Entry(record.timestamp(), record.action(), address, previous, delivery,
          inferred));
    }
    return new History(invitation.id().toHexString(), invitation.status(), invitation.email(),
        invitation.role(), invitation.expiresAt(),
        new Counts(sends, emailed, notEmailed, failed, copied, opened),
        firstSent, lastEmailed, lastOpened, entries);
  }

  private static String text(final Object value) {
    return value instanceof String string && !string.isBlank() ? string : null;
  }

  /** One invitation's history, oldest first, with its counts worked out. */
  public record History(
      String invitationId,
      String status,
      String email,
      String role,
      Instant expiresAt,
      Counts counts,
      Instant firstSentAt,
      Instant lastEmailedAt,
      Instant lastOpenedAt,
      List<Entry> entries) {
  }

  /**
   * {@code invitations} counts every send (the first, each resend, each change of address);
   * {@code emailed}, {@code notEmailed} and {@code failed} split them by what the mailer did.
   * Copied links are counted apart: the parent passed those on themselves.
   */
  public record Counts(
      int invitations,
      int emailed,
      int notEmailed,
      int failed,
      int linksCopied,
      int opened) {
  }

  /**
   * One thing that happened. {@code email} is the address the invitation went to at that point;
   * {@code delivery} is set on sends only, and {@code inferred} says it came from the date rule
   * in {@link #EMAIL_SWITCHED_ON} rather than being recorded at the time.
   */
  public record Entry(
      Instant at,
      String action,
      String email,
      String previousEmail,
      String delivery,
      boolean inferred) {
  }
}
