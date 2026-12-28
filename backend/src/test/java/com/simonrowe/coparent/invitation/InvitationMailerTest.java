package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.coparent.config.CoparentProperties;
import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class InvitationMailerTest {

  private static final String URL = "https://coparents.example/invitations/accept#token=abc";
  /** 18 December 2026, 15:00 UTC: a Friday in London. */
  private static final Instant EXPIRES = Instant.parse("2026-12-18T15:00:00Z");

  private final JavaMailSender sender = mock(JavaMailSender.class);

  @BeforeEach
  void realMessages() {
    when(sender.createMimeMessage())
        .thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
  }

  @Test
  void invitationSaysWhoWhatAndHowInBothParts() throws Exception {
    assertThat(mailer(true).send(invite("Simon Rowe", "co-parent")))
        .isEqualTo(InvitationMailer.Delivery.SENT);

    final MimeMessage message = sent();
    assertThat(message.getSubject())
        .isEqualTo("Simon Rowe invited you to join Rowe family on CoParent");
    assertThat(addresses(message.getAllRecipients())).containsExactly("kate@example.com");
    assertThat(addresses(message.getReplyTo())).containsExactly("simon@example.com");

    final String text = part(message, "text/plain");
    assertThat(text).contains(
        "Simon Rowe has invited you to join \"Rowe family\" on CoParent, as a parent.",
        "in Safari or Chrome",
        "Gmail or Google app",
        URL,
        "Turn on Face ID",
        "expires on Friday 18 December 2026",
        "ask Simon to send a new one");

    final String html = part(message, "text/html");
    assertThat(html).contains("<a href=\"" + URL + "\"", "Turn on Face ID</strong>");
  }

  @Test
  void bothPartsSayAnAccountIsNeededAndExplainTheTwoWaysToMakeOne() throws Exception {
    mailer(true).send(invite("Simon Rowe", "viewer"));

    final MimeMessage message = sent();
    assertThat(part(message, "text/plain")).contains(
        "YOU NEED TO CREATE AN ACCOUNT",
        "A. Continue with Google. The quickest way if kate@example.com is a Google account",
        "B. Email and password. Type kate@example.com, make up a password",
        "verify your address",
        "I already have a CoParent account",
        "looks after signing in for CoParent");
    assertThat(part(message, "text/html")).contains(
        "<strong>You need to create an account.</strong>",
        "Option A: Continue with Google</strong>",
        "Option B: Email and password</strong>",
        "<strong>kate@example.com</strong>",
        "verify your address",
        "looks after signing in for CoParent");
  }

  @Test
  void bothPartsLinkToTheHelpPageAndTheHtmlShowsTheVideosPicture() throws Exception {
    mailer(true).send(invite("Simon Rowe", "co-parent"));

    final MimeMessage message = sent();
    assertThat(part(message, "text/plain")).contains("https://coparents.example/help");
    assertThat(part(message, "text/html")).contains(
        "<a href=\"https://coparents.example/help\"><img",
        "src=\"https://coparents.example/videos/coparent-join-email.jpg\"",
        "alt=\"Video: how to join a family on CoParent\"");
  }

  @Test
  void viewerIsToldTheyChangeNothing() throws Exception {
    mailer(true).send(invite("Simon Rowe", "viewer"));

    assertThat(part(sent(), "text/plain")).contains("as a family viewer", "change nothing");
  }

  @Test
  void namesTypedByParentsAreEscapedInTheHtml() throws Exception {
    mailer(true).send(new InvitationMailer.Invite("kate@example.com", "<b>Simon</b>",
        "simon@example.com", "Rowe & <script>", "co-parent", URL, EXPIRES));

    final String html = part(sent(), "text/html");
    assertThat(html).contains("&lt;b&gt;Simon&lt;/b&gt;", "Rowe &amp; &lt;script&gt;")
        .doesNotContain("<script>", "<b>Simon</b>");
  }

  @Test
  void withNoInviterNameItStillReads() throws Exception {
    mailer(true).send(invite(null, "co-parent"));

    final MimeMessage message = sent();
    assertThat(message.getSubject()).startsWith("A parent invited you");
    assertThat(part(message, "text/plain")).contains("ask them to send a new one");
  }

  @Test
  void nothingIsSentWhenEmailIsOffAndItSaysSo() {
    assertThat(mailer(false).send(invite("Simon Rowe", "co-parent")))
        .isEqualTo(InvitationMailer.Delivery.DISABLED);
    mailer(false).joined(new InvitationMailer.Joined("simon@example.com", "Simon Rowe", "Kate",
        "Rowe family", "co-parent"));

    verify(sender, never()).send(any(MimeMessage.class));
  }

  @Test
  void failedSendIsReportedNotThrown() {
    doThrow(new MailSendException("down")).when(sender).send(any(MimeMessage.class));

    assertThat(mailer(true).send(invite("Simon Rowe", "co-parent")))
        .isEqualTo(InvitationMailer.Delivery.FAILED);
    mailer(true).joined(new InvitationMailer.Joined("simon@example.com", "Simon Rowe", "Kate",
        "Rowe family", "viewer"));
  }

  @Test
  void joinedNoticeNamesWhoJoined() throws Exception {
    mailer(true).joined(new InvitationMailer.Joined("simon@example.com", "Simon Rowe",
        "Kate Smith", "Rowe family", "viewer"));

    final MimeMessage message = sent();
    assertThat(message.getSubject()).isEqualTo("Kate Smith has joined Rowe family on CoParent");
    assertThat((String) message.getContent()).contains("Hi Simon,",
        "Kate Smith accepted your invitation", "as a family viewer",
        "https://coparents.example");
  }

  private static InvitationMailer.Invite invite(final String inviter, final String role) {
    return new InvitationMailer.Invite("kate@example.com", inviter, "simon@example.com",
        "Rowe family", role, URL, EXPIRES);
  }

  private InvitationMailer mailer(final boolean enabled) {
    return new InvitationMailer(sender, new CoparentProperties(true, "coparent",
        "https://coparents.example", "email", "noreply@example.com", enabled, "legacy",
        new CoparentProperties.Assistant(false, "model")));
  }

  private MimeMessage sent() {
    final ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender).send(captor.capture());
    final MimeMessage message = captor.getValue();
    try {
      // Sets each part's Content-Type, as sending would.
      message.saveChanges();
    } catch (jakarta.mail.MessagingException exception) {
      throw new IllegalStateException(exception);
    }
    return message;
  }

  private static List<String> addresses(final Address[] addresses) {
    return Arrays.stream(addresses).map(Address::toString).toList();
  }

  /** The first part of the given type anywhere in the message. */
  private static String part(final Part message, final String type) throws Exception {
    final List<String> found = new ArrayList<>();
    collect(message, type, found);
    assertThat(found).as("a %s part", type).isNotEmpty();
    return found.getFirst();
  }

  private static void collect(final Part part, final String type, final List<String> found)
      throws Exception {
    if (part.isMimeType(type)) {
      found.add(text(part));
      return;
    }
    if (part.getContent() instanceof Multipart multipart) {
      for (int index = 0; index < multipart.getCount(); index++) {
        final BodyPart child = multipart.getBodyPart(index);
        collect(child, type, found);
      }
    }
  }

  private static String text(final Part part) throws IOException, jakarta.mail.MessagingException {
    return (String) part.getContent();
  }
}
