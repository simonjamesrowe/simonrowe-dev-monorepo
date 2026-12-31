package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class HelperMailerTest {

  private static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
  private static final Helper ALEX =
      new Helper("h", "f", "alex@example.com", "Alex <b>", NOW, null, null);
  private static final Family FAMILY =
      new Family("f", "s", "owner@example.com", "Robin", "other@example.com", NOW);

  private final JavaMailSender sender = mock(JavaMailSender.class);

  @BeforeEach
  void realMessages() {
    when(sender.createMimeMessage())
        .thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
  }

  private HelperMailer mailer(final boolean on) {
    return new HelperMailer(sender, new BrainwaveProperties(true, "b", "m", "x", "y", false, 0, 0,
        "https://game.example", "noreply@example.com", on));
  }

  private MimeMessage sent() {
    final ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender).send(message.capture());
    return message.getValue();
  }

  /** The message as text, with the encoding that splits its lines undone. */
  private static String whole(final MimeMessage message) throws Exception {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    message.writeTo(out);
    return new String(jakarta.mail.internet.MimeUtility.decode(
        new java.io.ByteArrayInputStream(out.toByteArray()), "quoted-printable").readAllBytes(),
        StandardCharsets.UTF_8);
  }

  @Test
  void welcomeSaysThereIsNothingToAcceptAndHowToSeeProgress() throws Exception {
    assertThat(mailer(true).welcome(ALEX, FAMILY, "Pip and Ziggy")).isTrue();

    final MimeMessage message = sent();
    assertThat(message.getSubject())
        .isEqualTo("Robin has given you access to Not Learning is Concerning");
    assertThat(message.getAllRecipients()).extracting(Object::toString)
        .containsExactly("alex@example.com");
    assertThat(message.getReplyTo()).extracting(Object::toString)
        .containsExactly("owner@example.com");
    assertThat(whole(message)).contains("Pip and Ziggy", "There's nothing to accept",
        "https://game.example/grown-ups", "https://game.example/guide", "HOW TO SEE THEIR PROGRESS",
        "How to see their progress</h2>", "Hi Alex &lt;b&gt;,", "tell me what works");
  }

  @Test
  void feedbackGoesToTheOwnerAndRepliesGoToTheHelper() throws Exception {
    mailer(true).feedback(GrownUp.ofHelper(ALEX), FAMILY, "More maths please.");

    final MimeMessage message = sent();
    assertThat(message.getAllRecipients()).extracting(Object::toString)
        .containsExactly("owner@example.com");
    assertThat(message.getReplyTo()).extracting(Object::toString)
        .containsExactly("alex@example.com");
    assertThat(whole(message)).contains("More maths please.");
  }

  @Test
  void saysWhenNothingWasSent() {
    assertThat(mailer(false).welcome(ALEX, FAMILY, "Pip")).isFalse();
    verifyNoInteractions(sender);

    doThrow(new MailSendException("no")).when(sender).send(any(MimeMessage.class));
    assertThat(mailer(true).welcome(ALEX, FAMILY, "")).isFalse();
  }
}
