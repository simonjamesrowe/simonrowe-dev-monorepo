package com.simonrowe.dashboard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Article themes for the admin dashboard.
 *
 * <p>The list is fixed in configuration rather than discovered, so the chart stays comparable
 * week to week. Changing it is safe: every tag records the {@link #version()} of the list it was
 * made against, and the sweep re-tags anything tagged under another one.
 *
 * @param enabled whether the sweep tags anything; off in yml, on in production compose, so no
 *     test or laptop spends on the model
 * @param model the model that picks the themes
 * @param batchSize the most articles tagged per run
 * @param maxAttempts after this many failures an article is left untagged until the list changes
 * @param themes the themes, in display order; {@code other} must be one of them
 */
@ConfigurationProperties("dashboard.themes")
public record ThemeProperties(
    boolean enabled,
    String model,
    int batchSize,
    int maxAttempts,
    List<Theme> themes
) {

  public static final String OTHER = "other";

  /**
   * Applies defaults.
   *
   * @param enabled whether the sweep runs
   * @param model the model
   * @param batchSize articles per run
   * @param maxAttempts failures before giving up
   * @param themes the themes
   */
  public ThemeProperties {
    model = model == null || model.isBlank() ? "gpt-6-luna" : model;
    batchSize = batchSize <= 0 ? 20 : batchSize;
    maxAttempts = maxAttempts <= 0 ? 3 : maxAttempts;
    themes = themes == null ? List.of() : List.copyOf(themes);
  }

  /**
   * A short hash of every key and description, so a reworded description also re-tags.
   *
   * @return the list's version
   */
  public String version() {
    StringBuilder text = new StringBuilder();
    for (Theme theme : themes) {
      text.append(theme.key()).append('\u0000').append(theme.description()).append('\n');
    }
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(text.toString().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 6);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }

  /**
   * Whether a key is on the list.
   *
   * @param key a theme key
   * @return true when configured
   */
  public boolean has(final String key) {
    return themes.stream().anyMatch(theme -> theme.key().equals(key));
  }

  /**
   * One theme.
   *
   * @param key a stable identifier, stored on every tag
   * @param label what the dashboard shows
   * @param description what the model is told the theme covers
   */
  public record Theme(String key, String label, String description) {
  }
}
