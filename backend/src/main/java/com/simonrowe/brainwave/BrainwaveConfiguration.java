package com.simonrowe.brainwave;

import com.mongodb.client.MongoClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MongoConverter;

/** Brainwave's settings and its own database on the shared Mongo server. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BrainwaveProperties.class)
public class BrainwaveConfiguration {

  /**
   * The Brainwave database. Wrapped rather than published as a {@code MongoTemplate}, so nothing
   * that asks for a template by type can be handed the children's database by mistake.
   */
  @Bean
  BrainwaveMongo brainwaveMongo(final MongoClient client, final MongoConverter converter,
      final BrainwaveProperties properties) {
    return new BrainwaveMongo(new MongoTemplate(
        new SimpleMongoClientDatabaseFactory(
            client, properties.database()), converter));
  }

  @Bean
  BrainwaveArchive brainwaveArchive(final BrainwaveMongo mongo,
      final BrainwaveProperties properties) {
    return new BrainwaveArchive(mongo.template(), properties.mediaPath());
  }
}
