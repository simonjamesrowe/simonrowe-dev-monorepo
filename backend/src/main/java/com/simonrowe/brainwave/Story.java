package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Something to read, with its questions. Shared by every family, as the words are.
 *
 * <p>Its sentences are kept apart rather than worked out from the text, because three things
 * point at one: "Prove it" answers, the evidence for the rest, and the place the voice has reached.
 * They are numbered from 0 through the whole story.
 *
 * @param band the school years it is written for
 * @param position its place in the order new stories are offered
 * @param from where the story comes from
 * @param verse whether each sentence is a line of a poem, to be shown on a line of its own
 * @param status no child sees a story until a grown-up has read it
 * @param recording the story read aloud, or null until it has been recorded
 * @param failures how many times recording it has failed in a row
 */
@Document(Story.COLLECTION)
public record Story(@Id String id, String band, int position, String title, String about,
    String from, boolean verse, List<List<String>> paragraphs, List<StoryQuestion> questions,
    Status status, Recording recording, int failures, Instant createdAt) {

  public static final String COLLECTION = "stories";

  /** What a grown-up has said about it. */
  public enum Status {
    WAITING, APPROVED, LEFT_OUT
  }

  /**
   * The story read aloud.
   *
   * @param startsMs when each sentence starts
   */
  public record Recording(String file, List<Integer> startsMs, int durationMs) {
  }

  List<String> sentences() {
    return paragraphs.stream().flatMap(List::stream).toList();
  }

  /** The questions a grown-up has not taken out. */
  List<StoryQuestion> asked() {
    return questions.stream().filter(question -> !question.leftOut()).toList();
  }

  /** The number, from 0, of the paragraph a sentence is in. */
  int paragraphOf(final int sentence) {
    int last = -1;
    for (int paragraph = 0; paragraph < paragraphs.size(); paragraph++) {
      last += paragraphs.get(paragraph).size();
      if (sentence <= last) {
        return paragraph;
      }
    }
    throw new IllegalArgumentException("No sentence " + sentence + " in " + id);
  }
}
