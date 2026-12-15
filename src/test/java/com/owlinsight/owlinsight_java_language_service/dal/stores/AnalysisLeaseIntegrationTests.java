package com.owlinsight.owlinsight_java_language_service.dal.stores;

import com.owlinsight.owlinsight_java_language_service.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Leases in a real MongoDB (Testcontainers, requires Docker). */
@Tag("integration")
@DataMongoTest
@Import({TestcontainersConfiguration.class, AnalysisLeaseMongoStore.class})
class AnalysisLeaseIntegrationTests {
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    private AnalysisLeaseMongoStore leases;

    @Test
    void aLeaseIsLiveUntilItExpiresOrIsReleased() {
        UUID live = UUID.randomUUID();
        UUID expired = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        leases.renew(List.of(live, expired), NOW);
        leases.renew(List.of(live), NOW.plusSeconds(120));

        assertThat(leases.findLive(List.of(live, expired, unknown), NOW)).containsExactly(live);

        leases.release(live);
        assertThat(leases.findLive(List.of(live), NOW)).isEmpty();
    }
}
