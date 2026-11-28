package com.simonrowe.playlist;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * That something was listened to, kept for good.
 *
 * <p>The playlist itself forgets: a listened item expires 30 days after {@code listenedAt}
 * (V056's TTL index), "Clear listened" deletes them all at once, and a second listen overwrites
 * {@code listenedAt}. So the admin dashboard's weekly "listened" count cannot be read from it.
 * This is one row per piece of content, written by {@link PlaylistService#markListened}
 * alongside the playlist update, with {@code $min}/{@code $max} so a replay or a backfill can
 * never move the first listen later.
 *
 * <p>Backed up: nothing re-derives it once the playlist has forgotten.
 *
 * @param id {@code <TYPE>:<contentId>}, the same key as the playlist item
 * @param contentType what kind of content
 * @param contentId the aggregated article id or the blog id
 * @param firstListenedAt the first time it was played to the end
 * @param lastListenedAt the latest time
 * @param listens how many times it was played to the end
 */
@Document(collection = ListeningRecord.COLLECTION)
public record ListeningRecord(
    @Id String id,
    PlaylistContentType contentType,
    String contentId,
    Instant firstListenedAt,
    Instant lastListenedAt,
    int listens
) {

  public static final String COLLECTION = "listening_history";
}
