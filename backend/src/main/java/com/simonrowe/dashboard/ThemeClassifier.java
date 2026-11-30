package com.simonrowe.dashboard;

import java.util.List;

/** Picks themes for one article. An interface so the sweep is tested without a model. */
public interface ThemeClassifier {

  /**
   * Chooses themes.
   *
   * @param title the article's title
   * @param source who published it
   * @param summary the article's AI summary
   * @param themes the themes to choose from
   * @return the chosen keys, as the model gave them; the caller validates them
   */
  List<String> classify(String title, String source, String summary,
      List<ThemeProperties.Theme> themes);
}
