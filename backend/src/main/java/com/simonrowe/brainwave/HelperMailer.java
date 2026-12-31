package com.simonrowe.brainwave;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** The email that tells a helper they have been let in, and the one that brings feedback back. */
@Component
public class HelperMailer {

  static final String GAME = "Not Learning is Concerning";
  private static final Logger LOG = LoggerFactory.getLogger(HelperMailer.class);

  private final JavaMailSender mail;
  private final BrainwaveProperties properties;

  public HelperMailer(final JavaMailSender mail, final BrainwaveProperties properties) {
    this.mail = mail;
    this.properties = properties;
  }

  /** What a message says, and who a reply goes to. */
  private record Letter(String to, String replyTo, String subject, String text, String html) {
  }

  /**
   * Emails a helper how to start.
   *
   * @param children the children's nicknames, as in "Pip and Ziggy"; may be empty
   * @return whether it was really sent
   */
  boolean welcome(final Helper helper, final Family family, final String children) {
    final String who = children.isEmpty() ? "the children" : children;
    return send(new Letter(helper.email(), family.contact(),
        "%s has given you access to %s".formatted(family.ownerName(), GAME),
        text(helper, family.ownerName(), who), html(helper, family.ownerName(), who)));
  }

  /** Emails the owner what a helper said. It is on their Settings page as well. */
  void feedback(final GrownUp from, final Family family, final String said) {
    if (family.contact() != null) {
      send(new Letter(family.contact(), from.email(),
          "%s’s feedback on %s".formatted(from.name(), GAME), """
          %s wrote:

          %s

          Reply to this email to answer them. Everything they have said is in Settings: \
          %s/grown-ups/settings
          """.formatted(from.name(), said, properties.appUrl()), null));
    }
  }

  private boolean send(final Letter letter) {
    if (!properties.emailEnabled()) {
      LOG.info("An email to a grown-up was not sent: Brainwave email is off");
      return false;
    }
    try {
      final MimeMessage message = mail.createMimeMessage();
      final MimeMessageHelper built =
          new MimeMessageHelper(message, letter.html() != null, "UTF-8");
      built.setFrom(properties.emailFrom());
      built.setTo(letter.to());
      if (letter.replyTo() != null) {
        built.setReplyTo(letter.replyTo());
      }
      built.setSubject(letter.subject());
      if (letter.html() == null) {
        built.setText(letter.text());
      } else {
        built.setText(letter.text(), letter.html());
      }
      mail.send(message);
      return true;
    } catch (MailException | MessagingException exception) {
      LOG.warn("An email to a grown-up was not sent: {}", exception.getMessage());
      return false;
    }
  }

  private String text(final Helper helper, final String owner, final String children) {
    return """
        Hi %1$s,

        I've set up a learning game for %2$s, called %3$s, and I'd like you to help me run it. \
        Have a look round, see how they're getting on, and tell me what you think.

        There's nothing to accept. You can already get in:

        1. Open %4$s/grown-ups on a laptop or your phone, in Safari or Chrome.
        2. Press Sign in and use %5$s, the same way you sign in to CoParent: \
        "Continue with Google", or your email and password. Face ID doesn't work here.

        HOW TO SEE THEIR PROGRESS
        It's the first page you see. Choose a child at the top for their spelling, maths, \
        grammar and reading, and what they got wrong. Press "See what ... sees" to play the \
        game as they do. Nothing you do there counts.

        WHAT ELSE YOU CAN DO
        - Scan the week's school spellings: take a photo and they're in the game.
        - Look through the curriculum, watch the films, and choose what they practise next.
        - Send a child a well done, which pops up while they play.
        - Change a child's settings, or let them choose new secret pictures if they forget.
        - Set up a laptop for them to play on.

        A short video shows all of this: %4$s/guide

        WHAT DO YOU THINK?
        Please tell me what works and what doesn't. Press Help once you've signed in and \
        write it there, or just reply to this email.

        %6$s
        """.formatted(helper.name(), children, GAME, properties.appUrl(), helper.email(), owner);
  }

  private String html(final Helper helper, final String owner, final String children) {
    return """
        <!doctype html>
        <html lang="en"><body style="margin:0;padding:0;background:#eef4fb;">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="background:#eef4fb;padding:24px 12px;"><tr><td align="center">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="max-width:560px;background:#ffffff;border-radius:16px;padding:32px 28px;\
        font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,\
        sans-serif;color:#14284b;font-size:16px;line-height:1.5;"><tr><td>
        <h1 style="margin:0 0 16px;font-size:24px;line-height:1.25;">Help me run %3$s</h1>
        <p style="margin:0 0 12px;">Hi %1$s,</p>
        <p style="margin:0 0 20px;">I've set up a learning game for %2$s and I'd like you to \
        help me run it. Have a look round, see how they're getting on, and tell me what you \
        think.</p>
        <p style="margin:0 0 20px;"><a href="%4$s/grown-ups" style="display:inline-block;\
        background:#14284b;color:#ffffff;text-decoration:none;font-weight:700;\
        padding:14px 24px;border-radius:12px;">Open the grown-ups' pages</a></p>
        <p style="margin:0 0 24px;"><strong>There's nothing to accept.</strong> Press Sign in \
        and use <strong>%5$s</strong>, the same way you sign in to CoParent: &ldquo;Continue \
        with Google&rdquo;, or your email and password. Face ID doesn't work here. If the \
        button opens inside the Gmail app, use that app's menu to open it in Safari or \
        Chrome.</p>
        <p style="margin:0 0 8px;"><a href="%4$s/guide"><img src="%4$s/videos/game-helpers.jpg" \
        width="504" alt="Video: what you can see and do" style="display:block;width:100%%;\
        height:auto;border:0;border-radius:12px;"></a></p>
        <p style="margin:0 0 24px;font-size:14px;"><a href="%4$s/guide" \
        style="color:#1d4f91;">Watch the short video</a></p>
        <h2 style="margin:0 0 8px;font-size:18px;">How to see their progress</h2>
        <p style="margin:0 0 20px;">It's the first page you see. Choose a child at the top for \
        their spelling, maths, grammar and reading, and what they got wrong. Press &ldquo;See \
        what &hellip; sees&rdquo; to play the game as they do. Nothing you do there counts.</p>
        <h2 style="margin:0 0 8px;font-size:18px;">What else you can do</h2>
        <ul style="margin:0 0 20px;padding-left:20px;">
        <li>Scan the week's school spellings: take a photo and they're in the game.</li>
        <li>Look through the curriculum, watch the films, and choose what they practise \
        next.</li>
        <li>Send a child a well done, which pops up while they play.</li>
        <li>Change a child's settings, or let them choose new secret pictures if they \
        forget.</li>
        <li>Set up a laptop for them to play on.</li></ul>
        <h2 style="margin:0 0 8px;font-size:18px;">What do you think?</h2>
        <p style="margin:0 0 20px;">Please tell me what works and what doesn't. Press Help once \
        you've signed in and write it there, or just reply to this email.</p>
        <p style="margin:0;">%6$s</p>
        </td></tr></table></td></tr></table></body></html>
        """.formatted(esc(helper.name()), esc(children), GAME, esc(properties.appUrl()),
        esc(helper.email()), esc(owner));
  }

  private static String esc(final String text) {
    return HtmlUtils.htmlEscape(text);
  }
}
