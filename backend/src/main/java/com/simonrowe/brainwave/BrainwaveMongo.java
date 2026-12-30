package com.simonrowe.brainwave;

import org.springframework.data.mongodb.core.MongoTemplate;

/** The handle on Brainwave's own database. */
public record BrainwaveMongo(MongoTemplate template) {
}
