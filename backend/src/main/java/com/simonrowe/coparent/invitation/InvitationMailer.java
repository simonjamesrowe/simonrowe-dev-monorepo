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
 * Sends the invitation, written for someone who has never heard of CoParent: what it is, that
 * they need an account of their own, the two ways to make one (Google, or an email address and a
 * password, which must then be verified), and to open the link in Safari or Chrome rather than
 * inside the mail app (where Face ID cannot be set up). HTML with a plain-text twin, and the
 * reply goes to the person who sent it. The reusable token stays in the URL fragment.
 *
 * <p>The steps quote Auth0's sign-up page ("Welcome", "dev-igsu3mpz"). If that page is ever
 * branded, change them here, on the help page (HelpPage.tsx) and in docs/videos/coparent-join.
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

  String text(final Invite invite) {
    final String inviter = displayName(invite.inviterName());
    final String first = firstName(invite.inviterName());
    return """
        Hi,

        %s has invited you to join "%s" on CoParent, as %s.

        CoParent keeps the children's calendar, expenses, documents and messages in one \
        place for the family. %s

        YOU NEED TO CREATE AN ACCOUNT
        CoParent is private, so everyone needs their own account, even just to look. It \
        takes about two minutes.

        1. Open this link on your phone, in Safari or Chrome:
           %s
           If it opens inside the Gmail or Google app, use that app's menu to open it in \
        Safari or Chrome.

        2. Press "Create my account", then choose ONE of these:

           A. Continue with Google. The quickest way if %s is a Google account (every \
        Gmail address is). Press "Continue with Google" and pick that address. There is no \
        new password.

           B. Email and password. Type %s, make up a password and press "Continue". Then \
        look for an email asking you to verify your address and press the link in it. Come \
        back to this email, open the link above again, press "I already have a CoParent \
        account" and sign in.

           The page where you choose is headed "Welcome" and mentions "dev-igsu3mpz". It \
        is genuine: a company called Auth0 looks after signing in for CoParent.

        3. Turn on Face ID, your fingerprint or your phone's PIN when asked. From then on, \
        that is how you open CoParent.

        Stuck? Watch the one-minute video and read the answers to common questions: %s

        This invitation only works for %s and expires on %s. If it runs out, ask %s to \
        send a new one. Questions? Reply to this email and it goes to %s.
        """.formatted(inviter, invite.familyName(), roleNoun(invite.role()),
        roleSummary(invite.role()), invite.acceptUrl(), invite.recipient(),
        invite.recipient(), helpUrl(), invite.recipient(), date(invite.expiresAt()),
        first, first);
  }

  String html(final Invite invite) {
    final String inviter = esc(displayName(invite.inviterName()));
    final String family = esc(invite.familyName());
    final String email = esc(invite.recipient());
    final String first = esc(firstName(invite.inviterName()));
    final String button = """
        <p style="margin:0 0 24px;"><a href="%s" style="display:inline-block;\
        background:#0d9488;color:#ffffff;text-decoration:none;font-weight:600;\
        font-size:16px;padding:14px 24px;border-radius:12px;">Join %s</a></p>
        """.formatted(esc(invite.acceptUrl()), family);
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
        <p style="margin:0 0 20px;font-size:16px;"><strong>You need to create an \
        account.</strong> CoParent is private, so everyone needs their own, even just to \
        look. It takes about two minutes.</p>
        %s
        <p style="margin:0 0 8px;"><a href="%s"><img src="%s" width="504" \
        alt="Video: how to join a family on CoParent" style="display:block;width:100%%;\
        height:auto;border:0;border-radius:12px;"></a></p>
        <p style="margin:0 0 24px;font-size:14px;"><a href="%s" style="color:#0f766e;">\
        Watch the one-minute video, or read the answers to common questions</a></p>
        <h2 style="margin:0 0 12px;font-size:18px;">How to join, step by step</h2>
        <p style="margin:0 0 16px;font-size:16px;"><strong>1. Press the Join button on your \
        phone.</strong> It should open in Safari or Chrome. If it opens inside the Gmail or \
        Google app, use that app's menu to open it in Safari or Chrome.</p>
        <p style="margin:0 0 12px;font-size:16px;"><strong>2. Press &ldquo;Create my \
        account&rdquo;</strong>, then choose one of these:</p>
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0">
        <tr><td style="padding:14px 16px;background:#f0fdfa;border:1px solid #99f6e4;\
        border-radius:12px;font-size:16px;"><strong>Option A: Continue with \
        Google</strong><br>The quickest way if <strong>%s</strong> is a Google account \
        (every Gmail address is). Press &ldquo;Continue with Google&rdquo; and pick that \
        address. There is no new password.</td></tr>
        <tr><td style="height:10px;font-size:0;line-height:0;">&nbsp;</td></tr>
        <tr><td style="padding:14px 16px;background:#f8fafc;border:1px solid #e2e8f0;\
        border-radius:12px;font-size:16px;"><strong>Option B: Email and \
        password</strong><br>Type <strong>%s</strong>, make up a password and press \
        &ldquo;Continue&rdquo;. Then look for an email asking you to verify your address and \
        press the link in it. Come back to this email, press Join again, press &ldquo;I \
        already have a CoParent account&rdquo; and sign in.</td></tr>
        </table>
        <p style="margin:12px 0 16px;font-size:14px;color:#475569;">The page where you \
        choose is headed &ldquo;Welcome&rdquo; and mentions &ldquo;dev-igsu3mpz&rdquo;. It is \
        genuine: a company called Auth0 looks after signing in for CoParent.</p>
        <p style="margin:0 0 24px;font-size:16px;"><strong>3. Turn on Face ID</strong>, your \
        fingerprint or your phone's PIN when asked. From then on, that is how you open \
        CoParent.</p>
        %s
        <p style="margin:0;font-size:13px;color:#64748b;">This invitation only works for \
        %s and expires on %s. If it runs out, ask %s to send a new one. Questions? Reply to \
        this email and it goes to %s.</p>
        </td></tr></table>
        </td></tr></table>
        </body></html>
        """.formatted(inviter, family, esc(roleNoun(invite.role())),
        esc(roleSummary(invite.role())), button, esc(helpUrl()), esc(pictureUrl()),
        esc(helpUrl()), email, email, button, email, esc(date(invite.expiresAt())),
        first, first);
  }

  /** The public help page: the video, the two ways to sign up and the common questions. */
  private String helpUrl() {
    return properties.appUrl() + "/help";
  }

  /** The video's picture. Mail apps do not play video, so it links to the help page instead. */
  private String pictureUrl() {
    return properties.appUrl() + "/videos/coparent-join-email.jpg";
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
