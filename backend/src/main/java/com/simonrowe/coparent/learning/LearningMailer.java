package com.simonrowe.coparent.learning;

import com.simonrowe.brainwave.LearningReports.Week;
import com.simonrowe.coparent.config.CoparentProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** The Sunday email about how the children got on in the learning game. */
@Component
public class LearningMailer {

  private static final String FROM = "Not Learning is Concerning";
  private static final String LETTERS = "MTWTFSS";
  private static final Logger LOG = LoggerFactory.getLogger(LearningMailer.class);

  private final JavaMailSender mail;
  private final CoparentProperties properties;

  public LearningMailer(final JavaMailSender mail, final CoparentProperties properties) {
    this.mail = mail;
    this.properties = properties;
  }

  /** Somebody in the family. */
  record Recipient(ObjectId id, String name, String email) {
  }

  /** One child's week, by the name the family uses for them. */
  record Report(String name, Week week) {
  }

  /**
   * Sends one person the week.
   *
   * @return whether it was really sent
   */
  boolean week(final Recipient to, final List<Report> children) {
    final String page = properties.appUrl() + "/learning";
    try {
      final MimeMessage message = mail.createMimeMessage();
      final MimeMessageHelper built = new MimeMessageHelper(message, true, "UTF-8");
      built.setFrom(properties.emailFrom(), FROM);
      built.setTo(to.email());
      built.setSubject("%s’s week".formatted(names(children)));
      built.setText(text(to, children, page), html(to, children, page));
      mail.send(message);
      return true;
    } catch (MailException | MessagingException | UnsupportedEncodingException exception) {
      LOG.warn("A weekly learning email was not sent: {}", exception.getMessage());
      return false;
    }
  }

  private static String names(final List<Report> children) {
    final List<String> names = children.stream().map(Report::name).toList();
    final int last = names.size() - 1;
    return last == 0 ? names.getFirst()
        : "%s and %s".formatted(String.join(", ", names.subList(0, last)), names.get(last));
  }

  /** When the school next gives each child words, for whoever is going to add them. */
  private static String words(final List<Report> children) {
    return "Next week’s school spellings, if it’s term time: %s.".formatted(children.stream()
        .map(child -> "%s’s come on %s".formatted(child.name(), child.week().wordsNext()
            .getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK)))
        .collect(Collectors.joining(", ")));
  }

  private static String text(final Recipient to, final List<Report> children, final String page) {
    return """
        Hi %s,

        Here's what they did this week.

        %s

        See everything, and send them a well done: %s

        %s

        You get this because you're in their family on CoParent. To stop it, open the page \
        above and turn off "Email me every Sunday".
        """.formatted(LearningEmails.firstName(to.name()), children.stream()
            .map(child -> "%s\n%s".formatted(child.name().toUpperCase(Locale.UK),
                String.join("\n", child.week().lines()).replace("**", "")))
            .collect(Collectors.joining("\n\n")), page, words(children));
  }

  private static String html(final Recipient to, final List<Report> children, final String page) {
    return """
        <!doctype html>
        <html lang="en"><body style="margin:0;padding:0;background:#eef4fb;">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="background:#eef4fb;padding:24px 12px;"><tr><td align="center">
        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" \
        style="max-width:560px;background:#ffffff;border-radius:16px;padding:32px 28px;\
        font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,\
        sans-serif;color:#14284b;font-size:16px;line-height:1.5;"><tr><td>
        <h1 style="margin:0 0 16px;font-size:24px;line-height:1.25;">%s’s week</h1>
        <p style="margin:0 0 8px;">Hi %s, here’s what they did this week.</p>
        %s
        <p style="margin:24px 0;"><a href="%s" style="display:inline-block;\
        background:#14284b;color:#ffffff;text-decoration:none;font-weight:700;\
        padding:14px 24px;border-radius:12px;">See everything</a></p>
        <p style="margin:0 0 20px;">%s</p>
        <p style="margin:0;color:#5b6b85;font-size:13px;">You get this because you’re in their \
        family on CoParent. To stop it, press See everything and turn off &ldquo;Email me \
        every Sunday&rdquo;.</p>
        </td></tr></table></td></tr></table></body></html>
        """.formatted(esc(names(children)), esc(LearningEmails.firstName(to.name())),
        children.stream().map(LearningMailer::child).collect(Collectors.joining("\n")),
        esc(page), esc(words(children)));
  }

  private static String child(final Report child) {
    final List<Boolean> days = child.week().days();
    final String week = IntStream.range(0, days.size()).mapToObj(day -> """
        <td align="center" style="width:26px;height:26px;border-radius:13px;font-size:12px;\
        font-weight:700;%s">%s</td>""".formatted(days.get(day)
            ? "background:#1d7a5f;color:#ffffff;" : "background:#e6ecf4;color:#5b6b85;",
        LETTERS.charAt(day))).collect(Collectors.joining("<td style=\"width:4px;\"></td>"));
    return """
        <div style="border-top:1px solid #dbe4f0;padding:16px 0;">
        <h2 style="margin:0 0 6px;font-size:19px;">%s</h2>
        %s
        <table role="presentation" cellpadding="0" cellspacing="0" \
        aria-label="Days played: %d of 7"><tr>%s</tr></table></div>""".formatted(
        esc(child.name()), child.week().lines().stream()
            .map(line -> "<p style=\"margin:0 0 6px;\">%s</p>".formatted(bold(esc(line))))
            .collect(Collectors.joining()),
        days.stream().filter(played -> played).count(), week);
  }

  /** What is between each pair of {@code **}, in bold. */
  private static String bold(final String line) {
    final String[] parts = line.split("\\*\\*", -1);
    return IntStream.range(0, parts.length)
        .mapToObj(part -> part % 2 == 0 ? parts[part] : "<strong>" + parts[part] + "</strong>")
        .collect(Collectors.joining());
  }

  private static String esc(final String text) {
    return HtmlUtils.htmlEscape(text, "UTF-8");
  }
}
