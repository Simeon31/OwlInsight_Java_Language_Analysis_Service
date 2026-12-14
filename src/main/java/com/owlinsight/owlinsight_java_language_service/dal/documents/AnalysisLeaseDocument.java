package com.owlinsight.owlinsight_java_language_service.dal.documents;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.time.Instant;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Document("analysis_lease")
public class AnalysisLeaseDocument {
    @MongoId
    private String analysisId;
    @Field
    @Indexed(expireAfter = "1d") // MongoDB removes leases left behind by a crashed instance
    private Instant until;
}
