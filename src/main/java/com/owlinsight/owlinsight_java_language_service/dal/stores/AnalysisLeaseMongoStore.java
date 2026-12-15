package com.owlinsight.owlinsight_java_language_service.dal.stores;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisLeases;
import com.owlinsight.owlinsight_java_language_service.dal.documents.AnalysisLeaseDocument;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

@Repository
public class AnalysisLeaseMongoStore implements AnalysisLeases {
    private final MongoTemplate mongo;

    public AnalysisLeaseMongoStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void renew(Collection<UUID> analysisIds, Instant until) {
        for (UUID id : analysisIds) {
            mongo.upsert(query(where("analysisId").is(id.toString())), Update.update("until", until),
                    AnalysisLeaseDocument.class);
        }
    }

    @Override
    public Set<UUID> findLive(Collection<UUID> analysisIds, Instant now) {
        return mongo.find(query(where("analysisId").in(analysisIds.stream().map(UUID::toString).toList())
                        .and("until").gt(now)), AnalysisLeaseDocument.class).stream()
                .map(lease -> UUID.fromString(lease.getAnalysisId()))
                .collect(Collectors.toSet());
    }

    @Override
    public void release(UUID analysisId) {
        mongo.remove(query(where("analysisId").is(analysisId.toString())), AnalysisLeaseDocument.class);
    }
}
