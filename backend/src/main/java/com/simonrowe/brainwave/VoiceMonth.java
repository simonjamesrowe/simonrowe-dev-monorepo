package com.simonrowe.brainwave;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Characters sent to the voice in one calendar month (UTC), such as {@code 2027-01}. */
@Document(VoiceMonth.COLLECTION)
public record VoiceMonth(@Id String month, long characters, long extraCharacters) {

  public static final String COLLECTION = "voice_usage";
}
