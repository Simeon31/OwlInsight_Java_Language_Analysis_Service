package com.owlinsight.owlinsight_java_language_service.dal.documents;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface JavaAnalysisRequestMongoRepository extends MongoRepository<JavaAnalysisRequestDocument, String> {
    Optional<JavaAnalysisRequestDocument> findByRequestIdAndUserId(String requestId, String userId);

    List<JavaAnalysisRequestDocument> findByUserIdOrderByCreatedAtDesc(String userId, Pageable page);

    List<JavaAnalysisRequestDocument> findByStatusIn(Collection<AnalysisStatus> statuses);
}
