package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Something to read, with its questions. Shared by every family, as the words are.
 *
 * <p>Its sentences are kept apart rather than worked out from the text, because "Prove it" answers
 * and the evidence for the rest point at one. They are numbered from 0 through the whole story.
 *
 * @param band the school years it is written for
 * @param position its place in the order new stories are offered
 * @param from where the story comes from
 * @param verse whether each sentence is a line of a poem, to be shown on a line of its own
 * @param status no child sees a story until {@link StoryJudge} has checked it
 * @param note what the check said about it, for a grown-up, or null
 * @param failures how many times the check has been started without finishing
 */
@Document(Story.COLLECTION)
public record Story(@Id String id, String band, int position, String title, String about,
    String from, boolean verse, List<List<String>> paragraphs, List<StoryQuestion> questions,
    Status status, String note, int failures, Instant createdAt) {

  public static final String COLLECTION = "stories";

  /** Set by the check, and changed by a grown-up who disagrees with it. */
  public enum Status {
    WAITING, APPROVED, LEFT_OUT
  }

  List<String> sentences() {
    return paragraphs.stream().flatMap(List::stream).toList();
  }

  /** The questions that have not been taken out. */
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
