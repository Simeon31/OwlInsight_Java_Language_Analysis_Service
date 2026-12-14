package com.owlinsight.owlinsight_java_language_service.dal.documents;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface JavaSuggestionMongoRepository extends MongoRepository<JavaSuggestionDocument, String> {
    List<JavaSuggestionDocument> findByRequestId(String requestId);

    void deleteByRequestId(String requestId);
}
