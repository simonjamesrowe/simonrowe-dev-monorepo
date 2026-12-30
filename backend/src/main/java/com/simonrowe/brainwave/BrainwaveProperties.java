package com.simonrowe.brainwave;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for Brainwave, the children's learning game (spec 060).
 *
 * @param enabled whether the API answers at all
 * @param database the Mongo database holding everything about the families
 * @param mediaPath where voice recordings are kept; never under {@code uploads/}
 * @param model the model that reads a photographed word list and writes sentences
 * @param storyModel the model that writes new stories, which takes a better one
 * @param workerEnabled whether missing sentences and recordings are made in the background
 * @param monthlyVoiceCharacters most characters sent to the voice in a calendar month
 * @param monthlyExtraVoiceCharacters most of those that extra words may use
 * @param appUrl the address put in reminder emails
 * @param emailFrom the sender of reminder emails
 * @param emailEnabled whether reminder emails are sent
 */
@ConfigurationProperties("brainwave")
public record BrainwaveProperties(
    boolean enabled,
    String database,
    String mediaPath,
    String model,
    String storyModel,
    boolean workerEnabled,
    long monthlyVoiceCharacters,
    long monthlyExtraVoiceCharacters,
    String appUrl,
    String emailFrom,
    boolean emailEnabled
) {
}
