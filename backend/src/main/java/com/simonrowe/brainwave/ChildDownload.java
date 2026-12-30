package com.simonrowe.brainwave;

import com.simonrowe.brainwave.skills.Skills;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.bson.Document;
import org.bson.json.JsonWriterSettings;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Everything held about a child, for a grown-up to keep: every answer as a spreadsheet, and the
 * whole lot as it is stored.
 */
@Component
public class ChildDownload {

  /** Would otherwise make a spreadsheet run the cell as a formula. A minus number is left be. */
  private static final String FORMULA = "^[=+@\\t\\r].*|^-(?!\\d).*";
  private static final JsonWriterSettings READABLE =
      JsonWriterSettings.builder().indent(true).build();

  private final MongoTemplate mongo;
  private final WordBook book;

  public ChildDownload(final BrainwaveMongo mongo, final WordBook book) {
    this.mongo = mongo.template();
    this.book = book;
  }

  byte[] of(final Child child) {
    final ByteArrayOutputStream file = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(file)) {
      add(zip, "answers.csv", answers(child.id()));
      final Document details = mongo.findById(child.id(), Document.class, Child.COLLECTION);
      details.remove("pictureHash");
      add(zip, "everything/details.json", details.toJson(READABLE));
      for (final String collection : ChildRecords.BY_CHILD) {
        if (!collection.equals(PlaySession.COLLECTION)) {
          add(zip, "everything/" + collection + ".json", rows(child.id(), collection).stream()
              .map(row -> row.toJson(READABLE)).collect(Collectors.joining(",\n", "[\n", "\n]\n")));
        }
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
    return file.toByteArray();
  }

  private static void add(final ZipOutputStream zip, final String name, final String text)
      throws IOException {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(text.getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }

  private List<Document> rows(final String childId, final String collection) {
    return mongo.find(Query.query(Criteria.where("childId").is(childId)).with(Sort.by("_id")),
        Document.class, collection);
  }

  private String answers(final String childId) {
    final List<List<String>> lines = new ArrayList<>();
    rows(childId, Attempt.COLLECTION).forEach(row -> lines.add(line(row, "Spelling",
        pattern(text(row, "pattern")), "wordId", "wordId")));
    rows(childId, ReadingAttempt.COLLECTION).forEach(row -> lines.add(line(row, "Reading",
        text(row, "title"), "question", "answer")));
    for (final Course course : Course.values()) {
      rows(childId, course.attempts()).forEach(row -> lines.add(line(row,
          course == Course.MATHS ? "Maths" : "Grammar",
          Skills.named(text(row, "skill")).name(), "question", "answer")));
    }
    lines.sort(Comparator.comparing(List::getFirst));
    // The mark at the start is what makes Excel read the accents and signs properly.
    return "\uFEFF" + Stream.concat(Stream.of(List.of("When", "Subject", "Part", "Question",
            "Answer", "They put", "Go", "Right", "Points")), lines.stream())
        .map(line -> line.stream().map(ChildDownload::cell).collect(Collectors.joining(",")))
        .collect(Collectors.joining("\r\n", "", "\r\n"));
  }

  /** What a kind of word is called. One on the national lists only is of no special kind. */
  private String pattern(final String key) {
    final String label = book.label(key);
    return label == null ? "" : "Words with " + label;
  }

  private static List<String> line(final Document row, final String subject, final String part,
      final String question, final String answer) {
    return List.of(row.getDate("at").toInstant().atZone(SchoolDay.LONDON).toLocalDateTime()
            .withNano(0).toString().replace('T', ' '), subject, part, text(row, question),
        text(row, answer), text(row, "typed"), text(row, "go"),
        row.getBoolean("right", false) ? "yes" : "no", text(row, "points"));
  }

  private static String text(final Document row, final String field) {
    return row.get(field) == null ? "" : row.get(field).toString();
  }

  static String cell(final String text) {
    return '"' + (text.matches("(?s)" + FORMULA) ? "'" + text : text).replace("\"", "\"\"") + '"';
  }
}
