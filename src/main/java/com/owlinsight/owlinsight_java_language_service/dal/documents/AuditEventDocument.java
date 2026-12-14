package com.owlinsight.owlinsight_java_language_service.dal.documents;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AuditEventType;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code audit_event}: the insert-only audit log, see {@link AuditEvent}. The stored field names are the same
 * in the Java and the English service, so the two logs can be read or merged alike.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Document("audit_event")
@CompoundIndex(name = "user_events", def = "{'user_id': 1, 'occurred_at': -1}")
@CompoundIndex(name = "analysis_events", def = "{'analysis_id': 1, 'occurred_at': 1}")
public class AuditEventDocument {
    @MongoId
    private String eventId;
    @Field("event_type")
    private AuditEventType eventType;
    @Field("user_id")
    private String userId;
    @Field("analysis_id")
    private String analysisId;
    @Field("suggestion_id")
    private String suggestionId;
    @Field("old_value")
    private String oldValue;
    @Field("new_value")
    private String newValue;
    @Field("detail")
    private String detail;
    @Field("model")
    private String model;
    @Field("prompt_version")
    private String promptVersion;
    @Field("occurred_at")
    private Instant occurredAt;

    public static AuditEventDocument from(AuditEvent event) {
        UUID suggestionId = event.suggestionId();
        return new AuditEventDocument(event.eventId().toString(), event.eventType(), event.userId(),
                event.analysisId().toString(), suggestionId == null ? null : suggestionId.toString(),
                event.oldValue(), event.newValue(), event.detail(), event.model(), event.promptVersion(),
                event.occurredAt());
    }
}
