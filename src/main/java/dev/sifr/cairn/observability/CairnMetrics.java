package dev.sifr.cairn.observability;

import dev.sifr.cairn.domain.VerificationReport;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Registry-specific metrics. HTTP latency is already recorded by Boot's
 * {@code http.server.requests} timer; these instruments cover registry semantics.
 */
@Component
public class CairnMetrics {

    private final MeterRegistry registry;
    private final Counter cairnsCreated;
    private final Counter attestationsAppended;
    private final Counter verifications;

    public CairnMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.cairnsCreated = Counter.builder("cairn.cairns.created")
                .description("Cairns created")
                .register(registry);
        this.attestationsAppended = Counter.builder("cairn.attestations.appended")
                .description("Attestations appended to a chain")
                .register(registry);
        this.verifications = Counter.builder("cairn.chain.verifications")
                .description("Chain verification runs, tagged by outcome")
                .register(registry);
    }

    public void cairnCreated() {
        cairnsCreated.increment();
    }

    public void attestationAppended() {
        attestationsAppended.increment();
    }

    /** Runs a verification and records outcome-tagged count and latency. */
    public VerificationReport timeVerification(Supplier<VerificationReport> action) {
        Timer.Sample sample = Timer.start(registry);
        VerificationReport report = null;
        try {
            report = action.get();
            return report;
        } finally {
            String outcome = report == null ? "error" : report.outcome().name().toLowerCase(Locale.ROOT);
            if (report != null) {
                verifications.increment();
            }
            sample.stop(Timer.builder("cairn.chain.verify.duration")
                    .description("Time spent recomputing a chain")
                    .tag("outcome", outcome)
                    .register(registry));
        }
    }
}
