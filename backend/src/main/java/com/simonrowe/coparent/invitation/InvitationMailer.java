package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.config.CoparentProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Sends the invitation, written for someone who has never heard of CoParent: what it is, the
 * three steps to join, which address to sign up with, and to open the link in Safari or Chrome
 * rather than inside the mail app (where Face ID cannot be set up). HTML with a plain-text twin,
 * and the reply goes to the person who sent it. The reusable token stays in the URL fragment.
 */
@Component
public class InvitationMailer {

  private static final Logger LOG = LoggerFactory.getLogger(InvitationMailer.class);
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK);
  private static final ZoneId LONDON = ZoneId.of("Europe/London");

  private final JavaMailSender mailSender;
  private final CoparentProperties properties;

  public InvitationMailer(
      final JavaMailSender mailSender,
      final CoparentProperties properties) {
    this.mailSender = mailSender;
    this.properties = properties;
  }

  /**
   * The address that accepts an invitation. The token rides in the fragment, which browsers do
   * not send to any server, so it stays out of access logs and referrers.
   */
  public String acceptUrl(final String token) {
    return properties.appUrl() + "/invitations/accept#token=" + token;
  }

  /**
   * What happened to one invitation email. Recorded on the invitation's audit row, so its
   * history can say which sends really went out: until 2026-11-20 email was switched off in
   * production and every send reported success while nothing left the server.
   */
  public enum Delivery {
    /** The mail provider accepted it. Not proof it reached the inbox. */
    SENT("sent"),
    /** Email is switched off here, so nothing was sent. */
    DISABLED("not-sent"),
    /** The mail provider refused it or could not be reached. */
    FAILED("failed");

    private final String value;

    Delivery(final String value) {
      this.value = value;
    }

    /** The value stored on the audit row and returned by the history. */
    public String value() {
      return value;
    }
  }

  /**
   * Attempts delivery when explicitly enabled; the caller retains the stored invitation. Reports
   * {@link Delivery#DISABLED} rather than success when email is off, so nothing claims a send
   * that never happened.
   */
  public Delivery send(final Invite invite) {
    if (!properties.emailEnabled()) {
      return Delivery.DISABLED;
    }
    try {
      final MimeMessage message = mailSender.createMimeMessage();
      final MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
      helper.setFrom(properties.emailFrom());
      helper.setTo(invite.recipient());
      if (invite.inviterEmail() != null && !invite.inviterEmail().isBlank()) {
        helper.setReplyTo(invite.inviterEmail());
      }
      helper.setSubject(subject(invite));
      helper.setText(text(invite), html(invite));
      mailSender.send(message);
      return Delivery.SENT;
    } catch (MailException | MessagingException exception) {
      return Delivery.FAILED;
    }
  }

  /** Tells a parent that someone they invited has joined. Best-effort: logged, never thrown. */
  public void joined(final Joined joined) {
    if (!properties.emailEnabled() || joined.recipient() == null
        || joined.recipient().isBlank()) {
      return;
    }
    try {
      final MimeMessage message = mailSender.createMimeMessage();
      final MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
      helper.setFrom(properties.emailFrom());
      helper.setTo(joined.recipient());
      helper.setSubject("%s has joined %s on CoParent".formatted(joined.joinerName(),
          joined.familyName()));
      helper.setText("""
          Hi %s,

          %s accepted your invitation and has joined "%s" on CoParent as %s.

          Open CoParent: %s
          """.formatted(firstName(joined.recipientName()), joined.joinerName(),
          joined.familyName(), roleNoun(joined.role()), properties.appUrl()));
      mailSender.send(message);
    } catch (MailException | MessagingException exception) {
      LOG.warn("CoParent joined notice could not be sent: {}", exception.getMessage());
    }
  }

  static String subject(final Invite invite) {
    return "%s invited you to join %s on CoParent".formatted(
        displayName(invite.inviterName()), invite.familyName());
  }

  static String text(final Invite invite) {
    final String inviter = displayName(invite.inviterName());
    return """
        Hi,

        %s has invited you to join "%s" on CoParent, as %s.

        CoParent keeps the children's calendar, expenses, documents and messages in one \
        place for the family. %s

        Joining takes about two minutes:

        1. Open the link below on your phone, in Safari or Chrome. If it opens inside \
        the Gmail or Google app, use that app's menu to open it in Safari.
        2. Create your CoParent account with this email address: %s
           (If you already have a CoParent account, sign in instead.)
        3. When asked, turn on Face ID, your fingerprint or your phone's PIN. From then on, \
        that is how you open CoParent.

        Join %s: %s

        This invitation only works for %s and expires on %s. If it runs out, ask %s to \
        send a new one. Questions? Reply to this email and it goes to %s.
        """.formatted(inviter, invite.familyName(), roleNoun(invite.role()),
        roleSummary(invite.role()), invite.recipient(), invite.familyName(),
        invite.acceptUrl(), invite.recipient(), date(invite.expiresAt()),
        firstName(invite.inviterName()), firstName(invite.inviterName()));
  }

  String html(final Invite invite) {
    final String inviter = esc(displayName(invite.inviterName()));
    final String family = esc(invite.familyName());
    final String email = esc(invite.recipient());
    final String url = esc(invite.acceptUrl());
    final String first = esc(firstName(invite.inviterName()));
    return """
        <!doctype html>
        <html lang="en"><body style="margin:0;padding:0;background:#f1f5f9;">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="background:#f1f5f9;padding:24px 12px;">
        <tr><td align="center">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="max-width:560px;background:#ffffff;border-radius:16px;padding:32px 28px;\
        font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,\
        sans-serif;color:#0f172a;line-height:1.5;">
        <tr><td>
        <p style="margin:0 0 4px;font-size:13px;font-weight:600;color:#0d9488;\
        letter-spacing:.04em;text-transform:uppercase;">CoParent</p>
        <h1 style="margin:0 0 16px;font-size:24px;line-height:1.25;">%s has invited you \
        to join %s</h1>
        <p style="margin:0 0 16px;font-size:16px;">You are invited as %s. CoParent keeps \
        the children's calendar, expenses, documents and messages in one place for the \
        family. %s</p>
        <h2 style="margin:24px 0 8px;font-size:17px;">Joining takes about two minutes</h2>
        <ol style="margin:0 0 20px;padding-left:22px;font-size:16px;">
        <li style="margin-bottom:8px;"><strong>Open the button below on your phone</strong>, \
        in Safari or Chrome. If it opens inside the Gmail or Google app, use that app's menu \
        to open it in Safari.</li>
        <li style="margin-bottom:8px;"><strong>Create your CoParent account</strong> with \
        this email address: <strong>%s</strong>. If you already have one, sign in \
        instead.</li>
        <li><strong>Turn on Face ID</strong>, your fingerprint or your phone's PIN when \
        asked. From then on, that is how you open CoParent.</li>
        </ol>
        <p style="margin:0 0 24px;"><a href="%s" style="display:inline-block;\
        background:#0d9488;color:#ffffff;text-decoration:none;font-weight:600;\
        font-size:16px;padding:14px 24px;border-radius:12px;">Join %s</a></p>
        <p style="margin:0;font-size:13px;color:#64748b;">This invitation only works for \
        %s and expires on %s. If it runs out, ask %s to send a new one. Questions? Reply to \
        this email and it goes to %s.</p>
        </td></tr></table>
        </td></tr></table>
        </body></html>
        """.formatted(inviter, family, esc(roleNoun(invite.role())),
        esc(roleSummary(invite.role())), email, url, family, email,
        esc(date(invite.expiresAt())), first, first);
  }

  static String roleNoun(final String role) {
    return "viewer".equals(role) ? "a family viewer" : "a parent";
  }

  static String roleSummary(final String role) {
    return "viewer".equals(role)
        ? "As a family viewer you can see what the parents share with you, and change nothing."
        : "As a parent you see and add to everything, just as the other parent does.";
  }

  private static String date(final Instant instant) {
    return DATE.format(instant.atZone(LONDON));
  }

  private static String displayName(final String name) {
    return name == null || name.isBlank() ? "A parent" : name.strip();
  }

  private static String firstName(final String name) {
    if (name == null || name.isBlank()) {
      return "them";
    }
    final String trimmed = name.strip();
    final int space = trimmed.indexOf(' ');
    return space > 0 ? trimmed.substring(0, space) : trimmed;
  }

  private static String esc(final String value) {
    return HtmlUtils.htmlEscape(value == null ? "" : value);
  }

  /** Everything the invitation email says. {@code inviterEmail} becomes the reply-to. */
  public record Invite(
      String recipient,
      String inviterName,
      String inviterEmail,
      String familyName,
      String role,
      String acceptUrl,
      Instant expiresAt) {
  }

  /** A parent to tell that someone joined. */
  public record Joined(
      String recipient,
      String recipientName,
      String joinerName,
      String familyName,
      String role) {
  }
}
