package com.simonrowe.dashboard;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One route's requests in one UTC hour, as a histogram.
 *
 * <p>Percentiles cannot be averaged across hours, so each hour keeps its histogram and the
 * dashboard merges them over the window it shows. Written with {@code $inc} by
 * {@link LatencyRecorder} every few minutes, so the slices of one hour add up rather than
 * overwrite. Expired after 30 days by the TTL index V071 creates. Not backed up.
 *
 * @param id {@code <METHOD> <uri>|<hourStart>}
 * @param method the HTTP method
 * @param uri the route template, such as {@code /api/news/{articleId}/summary}
 * @param hourStart the start of the UTC hour
 * @param count requests completed in the hour
 * @param errors of which answered with a 5xx
 * @param totalMillis their summed duration
 * @param buckets requests per {@link LatencyStats#BOUNDS_MS} bucket, keyed {@code b<upper bound
 *     in ms>}; not cumulative, and only buckets that held a request
 * @param overflow requests slower than the largest bound
 */
@Document(collection = LatencyHour.COLLECTION)
public record LatencyHour(
    @Id String id,
    String method,
    String uri,
    Instant hourStart,
    long count,
    long errors,
    double totalMillis,
    Map<String, Long> buckets,
    long overflow
) {

  public static final String COLLECTION = "latency_hours";

  /** The prefix on a bucket key, so no field name starts with a digit. */
  static final String BUCKET_PREFIX = "b";
}
