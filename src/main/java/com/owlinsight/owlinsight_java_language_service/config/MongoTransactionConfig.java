package com.owlinsight.owlinsight_java_language_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Multi-document transactions, so an aggregate spread over several collections (request, diagnostics,
 * suggestions) is saved all-or-nothing. Spring Boot does not register a Mongo transaction manager by itself.
 * Transactions need a replica set: MongoDB Atlas always is one, and so is the Testcontainers MongoDB.
 */
@Configuration
@EnableTransactionManagement
public class MongoTransactionConfig {
    @Bean
    public MongoTransactionManager transactionManager(MongoDatabaseFactory databaseFactory) {
        return new MongoTransactionManager(databaseFactory);
    }
}
