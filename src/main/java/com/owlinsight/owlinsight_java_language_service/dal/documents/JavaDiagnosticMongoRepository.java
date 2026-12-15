package com.owlinsight.owlinsight_java_language_service.dal.documents;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface JavaDiagnosticMongoRepository extends MongoRepository<JavaDiagnosticDocument, String> {
    List<JavaDiagnosticDocument> findByRequestId(String requestId);

    void deleteByRequestId(String requestId);
}
