package com.simonrowe.dataops;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.playlist.ListeningRecord;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Listening history is the only record of a listen once the playlist has forgotten it (30 days,
 * or "Clear listened"), so nothing re-derives it: it has to survive a backup and restore, and a
 * "clear content" must never wipe it.
 */
class ListeningHistoryBackupCoverageTest {

  @SuppressWarnings("unchecked")
  private static Collection<String> constant(final Class<?> type, final String fieldName)
      throws Exception {
    Field field = type.getDeclaredField(fieldName);
    field.setAccessible(true);
    return (Collection<String>) field.get(null);
  }

  @Test
  void listeningHistoryIsBackedUpAndRestoredButNeverCleared() throws Exception {
    List<String> restore = new ArrayList<>();
    restore.addAll(constant(RestoreService.class, "IMPORT_ORDER_INDEPENDENT"));
    restore.addAll(constant(RestoreService.class, "IMPORT_ORDER_DEPENDENT"));

    assertThat(constant(BackupService.class, "BACKUP_COLLECTIONS"))
        .contains(ListeningRecord.COLLECTION);
    assertThat(restore).contains(ListeningRecord.COLLECTION);
    assertThat(constant(ClearService.class, "COLLECTIONS"))
        .doesNotContain(ListeningRecord.COLLECTION);
  }
}
