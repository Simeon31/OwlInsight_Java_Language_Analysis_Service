package com.owlinsight.owlinsight_java_language_service.bll.services;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

class ActiveAnalysesTest {
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final InMemoryAnalysisLeases leases = spy(new InMemoryAnalysisLeases());
    private final ActiveAnalyses active = new ActiveAnalyses(leases, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID id = UUID.randomUUID();

    @Test
    void holdsALeaseUntilTheAnalysisIsFinished() {
        active.started(id);
        assertThat(leases.untilById).containsEntry(id, NOW.plus(ActiveAnalyses.LEASE_DURATION));

        active.finished(id);
        assertThat(leases.untilById).isEmpty();

        active.renewLeases();
        assertThat(leases.untilById).isEmpty();
    }

    @Test
    void aRerunKeepsItsLeaseWhenTheFirstRunFinishesLate() {
        active.started(id);
        active.started(id);

        active.finished(id);

        assertThat(leases.untilById).containsKey(id);
    }

    @Test
    void aDatabaseOutageDoesNotStopTheAnalysisAndTheLeaseIsRenewedLater() {
        doThrow(new IllegalStateException("database down")).doCallRealMethod().when(leases).renew(any(), any());

        assertThatCode(() -> active.started(id)).doesNotThrowAnyException();
        active.renewLeases();

        assertThat(leases.untilById).containsKey(id);
    }
}
