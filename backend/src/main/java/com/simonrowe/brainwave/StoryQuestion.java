package com.simonrowe.brainwave;

import java.util.List;

/**
 * One question about a story.
 *
 * @param number its place among the story's questions, from 1. A child's answers are stored under
 *     it, so questions are never reordered or renumbered
 * @param choices what to choose from, or empty when nothing is chosen from a list
 * @param answers the right choice, or every word that would do. Empty when a sentence is asked
 *     for, because then the evidence is the answer
 * @param evidence the numbers of the sentences that show it
 * @param because why, in a sentence, shown once the question is over
 * @param leftOut whether the check or a grown-up has taken it out
 */
public record StoryQuestion(int number, Type type, Ask ask, String text, List<String> choices,
    List<String> answers, List<Integer> evidence, String because, boolean leftOut) {

  /** What the question practises, following the reading curriculum for Years 3 to 6. */
  public enum Type {
    FIND("Find it"),
    MEANING("Word meaning"),
    INFER("Read between the lines"),
    PROVE("Prove it"),
    PREDICT("What happens next"),
    SUM_UP("Sum it up"),
    AUTHOR("How it’s written");

    private final String label;

    Type(final String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  /** How it is answered: choosing, copying one word, or picking a sentence in the story. */
  public enum Ask {
    CHOICE, WORD, SENTENCE
  }

  StoryQuestion withChoices(final List<String> shown) {
    return new StoryQuestion(number, type, ask, text, shown, answers, evidence, because, leftOut);
  }

  /** The answer in words. More than one sentence can prove something, so the first is given. */
  String answer(final Story story) {
    return ask == Ask.SENTENCE ? story.sentences().get(evidence.getFirst()) : answers.getFirst();
  }
}
