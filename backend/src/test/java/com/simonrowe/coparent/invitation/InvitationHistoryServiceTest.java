package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.coparent.model.AuditRecord;
import com.simonrowe.coparent.model.Invitation;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

/** How an invitation's audit rows become its history, including rows from before delivery. */
class InvitationHistoryServiceTest {

  private static final ObjectId FAMILY = new ObjectId();
  private static final Invitation INVITATION = new Invitation(new ObjectId(), FAMILY,
      "new@example.com", "co-parent", "pending", "token", Instant.parse("2026-12-11T19:23:00Z"),
      Instant.parse("2026-12-18T19:23:00Z"), null, null, null, null,
      Instant.parse("2026-10-08T13:59:00Z"), Instant.parse("2026-12-11T19:23:00Z"), null);

  /**
   * The shape of a real invitation's trail: five sends while email was off, then sends, copied
   * links and a change of address once it was on, all written before the outcome was recorded.
   */
  @Test
  void sendsBeforeEmailWasSwitchedOnCountAsNotEmailed() {
    final List<AuditRecord> rows = new ArrayList<>();
    rows.add(row("2026-10-08T13:59:00Z", "create", Map.of("email", "old@example.com")));
    for (final String at : List.of("2026-10-14T05:39:00Z", "2026-10-17T08:03:00Z",
        "2026-10-24T16:22:00Z", "2026-11-06T09:08:00Z", "2026-11-20T08:43:00Z",
        "2026-11-20T08:47:00Z", "2026-12-06T21:09:00Z")) {
      rows.add(row(at, "resend", Map.of()));
    }
    rows.add(row("2026-12-06T21:09:30Z", "copy-link", Map.of()));
    rows.add(row("2026-12-07T10:46:00Z", "change-email",
        Map.of("email", "new@example.com", "previousEmail", "old@example.com")));
    rows.add(row("2026-12-07T10:47:00Z", "copy-link", Map.of()));
    rows.add(row("2026-12-08T14:45:00Z", "resend", Map.of()));
    rows.add(row("2026-12-11T19:23:00Z", "resend", Map.of()));
    rows.add(row("2026-12-11T19:24:00Z", "copy-link", Map.of()));

    final InvitationHistoryService.History history =
        InvitationHistoryService.build(INVITATION, rows);

    assertThat(history.counts()).isEqualTo(new InvitationHistoryService.Counts(11, 6, 5, 0, 3, 0));
    assertThat(history.firstSentAt()).isEqualTo(Instant.parse("2026-10-08T13:59:00Z"));
    assertThat(history.lastEmailedAt()).isEqualTo(Instant.parse("2026-12-11T19:23:00Z"));
    assertThat(history.entries()).first().satisfies(entry -> {
      assertThat(entry.delivery()).isEqualTo("not-sent");
      assertThat(entry.inferred()).isTrue();
      assertThat(entry.email()).isEqualTo("old@example.com");
    });
    final InvitationHistoryService.Entry moved = history.entries().get(9);
    assertThat(moved.action()).isEqualTo("change-email");
    assertThat(moved.email()).isEqualTo("new@example.com");
    assertThat(moved.previousEmail()).isEqualTo("old@example.com");
    assertThat(history.entries().get(11).email())
        .as("later sends go to the new address").isEqualTo("new@example.com");
  }

  @Test
  void recordedOutcomeWinsOverTheDateRule() {
    final InvitationHistoryService.History history = InvitationHistoryService.build(INVITATION,
        List.of(
            row("2026-10-08T13:59:00Z", "create",
                Map.of("email", "a@example.com", "delivery", "sent")),
            row("2026-12-13T10:00:00Z", "resend", Map.of("delivery", "failed")),
            row("2026-12-13T11:00:00Z", "resend", Map.of("delivery", "not-sent")),
            row("2026-12-13T12:00:00Z", "opened", Map.of()),
            row("2026-12-13T12:05:00Z", "accept", Map.of()),
            row("2026-12-13T12:05:01Z", "accept", Map.of())));

    assertThat(history.counts()).isEqualTo(new InvitationHistoryService.Counts(3, 1, 1, 1, 0, 1));
    assertThat(history.entries()).extracting(InvitationHistoryService.Entry::inferred)
        .containsOnly(false);
    assertThat(history.entries()).extracting(InvitationHistoryService.Entry::action)
        .as("a retried accept is one join").containsExactly(
            "create", "resend", "resend", "opened", "accept");
    assertThat(history.lastOpenedAt()).isEqualTo(Instant.parse("2026-12-13T12:00:00Z"));
    assertThat(history.entries().get(3).delivery()).as("only sends have a delivery").isNull();
  }

  private static AuditRecord row(
      final String at, final String action, final Map<String, Object> changes) {
    final Instant instant = Instant.parse(at);
    return new AuditRecord(new ObjectId(), FAMILY, "invitation",
        INVITATION.id().toHexString(), action, "auth0|alice", changes, instant, instant, instant,
        null);
  }
}
