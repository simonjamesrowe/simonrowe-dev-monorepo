package com.simonrowe.coparent.concern;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pins concerns-log evidence to its own volume in production. Without it the files live in the
 * backend container's writable layer, and every deploy recreates {@code backend}, so every
 * deploy would delete every screenshot and voice note while the concerns went on naming them.
 */
class ConcernEvidencePersistenceTest {

  private static final Path COMPOSE = Path.of("..", "docker-compose.prod.yml");
  private static final String MOUNT_POINT = "/workspace/coparent-concerns";

  @Test
  void evidenceIsOnNamedVolumeAtTheConfiguredAbsolutePath() throws IOException {
    final List<String> backend = serviceBlock("backend");

    assertThat(backend).anySatisfy(line -> assertThat(line.trim())
        .isEqualTo("- coparent-concerns:" + MOUNT_POINT));
    assertThat(backend).anySatisfy(line -> assertThat(line.trim())
        .isEqualTo("COPARENT_CONCERN_PATH: " + MOUNT_POINT + "/"));
    assertThat(Files.readString(COMPOSE)).containsPattern("(?m)^  coparent-concerns:\\s*$");
  }

  @Test
  void evidenceIsNotUnderTheUnauthenticatedUploadsPath() {
    assertThat(MOUNT_POINT).doesNotStartWith("/workspace/uploads");
  }

  private List<String> serviceBlock(final String service) throws IOException {
    final List<String> lines = Files.readAllLines(COMPOSE);
    final int start = lines.indexOf("  " + service + ":");
    assertThat(start).as("no `%s` service in the compose file", service).isNotNegative();
    int end = start + 1;
    while (end < lines.size() && !lines.get(end).matches("^ {2}\\S.*")) {
      end++;
    }
    return lines.subList(start, end);
  }
}
