package com.simonrowe.embedding;

import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingConfig {

  /**
   * A bound on runaway input, not a size limit. Past this many chunks the splitter does not stop:
   * it returns everything left as one last chunk. At 100, an article of over 50,000 tokens ended
   * in a chunk the embedding model refuses.
   */
  static final int MAX_CHUNKS = 10_000;

  @Bean
  public TokenTextSplitter tokenTextSplitter() {
    return TokenTextSplitter.builder()
        .withChunkSize(500)
        .withMinChunkSizeChars(100)
        .withMinChunkLengthToEmbed(5)
        .withMaxNumChunks(MAX_CHUNKS)
        .withKeepSeparator(true)
        .build();
  }
}
