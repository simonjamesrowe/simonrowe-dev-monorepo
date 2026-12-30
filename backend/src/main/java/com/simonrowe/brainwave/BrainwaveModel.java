package com.simonrowe.brainwave;

import com.simonrowe.meals.MealsModel;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

/**
 * Brainwave's one way to ask a model anything: a single call that must answer in a JSON schema,
 * with no tools, bounded at 45 seconds, and kept out of the traces.
 */
@Component
public class BrainwaveModel {

  private final MealsModel caller;

  public BrainwaveModel(final ChatModel chatModel, final BrainwaveProperties properties) {
    // The meals call is already exactly this shape; only the model name differs.
    this.caller = new MealsModel(chatModel, properties.model());
  }

  /** Asks about some text, or about an image when there is one, and returns the JSON. */
  public String ask(final String instructions, final String text, final byte[] image,
      final String imageType, final String schema) {
    return caller.structured(instructions, text, image, imageType, schema);
  }
}
