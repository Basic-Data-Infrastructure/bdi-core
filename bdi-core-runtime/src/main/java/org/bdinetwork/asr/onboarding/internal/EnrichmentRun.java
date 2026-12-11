package org.bdinetwork.asr.onboarding.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.transaction.Transactional;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.onboarding.EnrichmentStep;
import org.bdinetwork.asr.onboarding.EnrichmentView;
import org.bdinetwork.asr.onboarding.GuardView;
import org.bdinetwork.asr.onboarding.OnboardingEnricher;
import org.bdinetwork.asr.onboarding.ReviewEnricher;
import org.bdinetwork.asr.onboarding.SubmissionEnricher;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.internal.persistence.EnrichmentRunRecordRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/// An orchestration collaborator that runs enrichment for one lifecycle trigger. A run repeats full sequential passes
/// over the resolved enrichers' steps and stops when a whole pass produces no new facts or a guard blocks a write. Every
/// run persists an [EnrichmentRunRecord] carrying the trigger, the SUCCEEDED/FAILED/CONFLICT status, the failure reason
/// and the identifier writes the guard blocked.
///
/// @apiNote Enrichers are invoked only from here, on a lifecycle trigger; evaluation derives its verdict without them.
///          How the run drives steps and guards: `bdi-core/docs/arc42/05-building-blocks/onboarding-enrichment-seam.md`.
/// @implNote Each trigger owns its family: [#runSubmission] resolves the [SubmissionEnricher] and runs synchronously,
///           [#onExternalEnrichmentTriggered] resolves the [ReviewEnricher] on the asynchronous review-start event, and
///           [#runManual] runs both. A step failure is caught and recorded rather than propagated into the transition;
///           there are no automatic retries, so recovery is the manual "Enrich now" re-run.
@ApplicationScoped
class EnrichmentRun {

    private static final Logger LOG = Logger.getLogger(EnrichmentRun.class);

    /// Safety cap on passes. A converging run takes a couple of passes — one producing facts, then one recording none —
    /// so this bound only stops an enricher that keeps emitting genuinely new, guard-admitted facts.
    private static final int MAX_PASSES = 10;

    private final OnboardingEnrichments enrichments;
    private final OnboardingGuards guards;
    private final OnboardingRequestRepository requests;
    private final EnrichmentRunRecordRepository runRecords;
    private final ObjectMapper objectMapper;

    /// The per-call timeout each step is handed. A synchronous step ignores it; a step that bounds an asynchronous wait
    /// caps that wait on it. Configurable via `asr.enrichment.step-timeout`, default 30s.
    private final Duration stepTimeout;

    EnrichmentRun(
            OnboardingEnrichments enrichments,
            OnboardingGuards guards,
            OnboardingRequestRepository requests,
            EnrichmentRunRecordRepository runRecords,
            ObjectMapper objectMapper,
            @ConfigProperty(name = "asr.enrichment.step-timeout", defaultValue = "PT30S") Duration stepTimeout) {
        this.enrichments = enrichments;
        this.guards = guards;
        this.requests = requests;
        this.runRecords = runRecords;
        this.objectMapper = objectMapper;
        this.stepTimeout = stepTimeout;
    }

    /// Runs the already-resolved `enrichers` for `request` synchronously and persists the run record. Resolving the
    /// trigger family's country enricher is the caller's job — see
    /// [#runSubmission], [#runManual], [#onExternalEnrichmentTriggered].
    ///
    /// @implNote Repeats full sequential passes over `enrichers`, and within each enricher over its composed steps,
    ///           until a pass records no new facts; a [MAX_PASSES] cap bounds an enricher that keeps producing. A later
    ///           pass reads the identifiers and Evidence earlier writes recorded, so a step whose input only appeared
    ///           mid-run still gets its turn. One step failure leaves every sibling step and enricher to run and every
    ///           fact already recorded in place. A step whose guard verdict blocks a write still writes its survivors; a
    ///           collision with a protected identifier then ends the run, so no later step and no further pass runs
    ///           (ADR-00032 §6), while a country or name block is only recorded and the run carries on. The record
    ///           carries one [EnricherOutcome] per resolved enricher; the run-level [EnrichmentRunRecord.Status] is
    ///           CONFLICT after such a collision, else FAILED once any enricher failed, with `failureReason` naming the
    ///           conflicting step and joining every failing enricher's reason.
    /// @param request   the request to enrich; its identifier collection may be extended in place
    /// @param enrichers the assembled enrichers to run, already resolved for the active trigger family
    void run(
            OnboardingRequest request,
            List<? extends OnboardingEnricher> enrichers,
            EnrichmentRunRecord.TriggerKind trigger) {
        var ledger = new RunLedger();
        int pass = 0;
        boolean progressed;
        do {
            progressed = runPass(request, enrichers, trigger, ledger);
            pass++;
            if (ledger.conflict != null) {
                break;
            }
            if (progressed && pass >= MAX_PASSES) {
                LOG.warnf("Enrichment Run (%s) for request %s hit the %d-pass cap while still producing new facts;"
                        + " terminating to stay bounded", trigger, request.id, MAX_PASSES);
                break;
            }
        } while (progressed);

        persistRunRecord(request, trigger, ledger);
    }

    /// Runs one pass: every enricher's composed [EnrichmentStep]s, each once, through `enrich -> guard.vet -> write`,
    /// stopping after the first step whose verdict blocked a write. The enricher loop exists only to group outcomes.
    ///
    /// @implNote A step derives from an [EnrichmentView] of the request as it stands, every write so far included, a
    ///           sibling's in this pass too: that is what lets a step see its own earlier output and not derive it
    ///           again, and lets a step use a sibling's output without waiting a pass. The view is shared until a step
    ///           writes or fails, then rebuilt for the next step, so a pass of steps that write nothing builds it once.
    /// @return whether any step recorded a surviving fact, the loop's termination signal next to a conflict
    private boolean runPass(
            OnboardingRequest request,
            List<? extends OnboardingEnricher> enrichers,
            EnrichmentRunRecord.TriggerKind trigger,
            RunLedger ledger) {
        var view = new CurrentView(request);
        boolean progressed = false;
        for (var enricher : enrichers) {
            // Keyed on the enricher's stable name so all its steps fold into one per-enricher outcome.
            var accumulator = ledger.accumulators.computeIfAbsent(enricher.getName(), OutcomeAccumulator::new);
            for (var step : enricher.steps()) {
                progressed |= runStep(request, view, step, enricher.getName(), trigger, ledger, accumulator);
                if (ledger.conflict != null) {
                    return progressed;
                }
            }
        }
        return progressed;
    }

    /// Runs one step's triple: the step derives, the guard vets that step's proposed facts, and the step persists its
    /// own survivors. A throwing step, or a view that cannot be built for it, folds FAILED into its enricher's
    /// accumulator and leaves its siblings to run.
    ///
    /// @return whether this step recorded at least one surviving fact
    private <F extends EnrichmentFact> boolean runStep(
            OnboardingRequest request,
            CurrentView view,
            EnrichmentStep<F> step,
            String enricherName,
            EnrichmentRunRecord.TriggerKind trigger,
            RunLedger ledger,
            OutcomeAccumulator accumulator) {
        try {
            var result = step.enrich(view.get(), stepTimeout);
            if (result.wasTimedOut()) {
                // A no-change verdict: it skips vet and write, counts as no progress, and is retried on the next pass
                // or the next run.
                accumulator.recordTimedOut(step.getName());
                return false;
            }
            // The view is built here, per step, so the guard sees every write already made in this run, the previous
            // step's included. Record the guard's blocked writes before calling write, so a throwing write cannot lose
            // them. write sees only survivors, which is what keeps the step's own writer on a guarded path.
            var verdict = guards.vet(GuardView.of(request), result.facts());
            ledger.recordBlocked(verdict.blocked(), enricherName, step.getName());
            step.write(verdict.survivors(), request);
            if (!verdict.survivors().isEmpty()) {
                view.invalidate();
            }
            accumulator.recordCompleted(step.getName(), result.isEmpty());
            return !verdict.survivors().isEmpty();
        } catch (RuntimeException failure) {
            // A write that threw may have landed part of its survivors, so the next step reads the request afresh.
            view.invalidate();
            accumulator.recordFailure(Failures.reasonOf(failure), step.getName());
            LOG.warnf(failure,
                    "Enrichment Run (%s) for request %s failed in step %s of %s; sibling steps and enrichers still run"
                            + " and the FAILED outcome lands on the run record — recover via the manual 'Enrich now'"
                            + " trigger",
                    trigger, request.id, step.getName(), enricherName);
            return false;
        }
    }

    /// Runs the request's [SubmissionEnricher] synchronously, resolved first-match by Intake Country. This is the
    /// submit and resubmit trigger.
    void runSubmission(OnboardingRequest request) {
        run(request, resolve(request, SubmissionEnricher.class), EnrichmentRunRecord.TriggerKind.SUBMISSION);
    }

    /// Runs both trigger families synchronously: the request's [SubmissionEnricher], then its [ReviewEnricher]. This is
    /// the admin "Enrich now" button.
    ///
    /// @apiNote Submit family before review family, so a submit-minted VAT is available to the review family's VIES
    ///          step. The admin waits for the answer, so the networked review-family poll runs on this thread and its
    ///          failure reaches their response.
    /// @param request the request to enrich; its identifier collection may be extended in place
    void runManual(OnboardingRequest request) {
        var both = new ArrayList<OnboardingEnricher>();
        both.addAll(resolve(request, SubmissionEnricher.class));
        both.addAll(resolve(request, ReviewEnricher.class));
        run(request, both, EnrichmentRunRecord.TriggerKind.MANUAL);
    }

    /// Reloads the triggered request and runs its resolved [ReviewEnricher]. Delivered as a CDI asynchronous event
    /// ([ExternalEnrichmentTriggered], re-fired by [AfterCommitEnrichmentDispatch] once the transition committed), so
    /// the run gets its own thread and transaction off the transition's hot path.
    ///
    /// @apiNote The run fires no further event, so a late external result lands once and a cascade from it waits for the
    ///          next trigger. A missing request or a country with no review enricher makes this a no-op; the review
    ///          screen reads the persisted run record, not a return value.
    @Transactional
    void onExternalEnrichmentTriggered(@ObservesAsync ExternalEnrichmentTriggered triggered) {
        requests.findByIdOptional(triggered.id()).filter(request -> !request.deleted).ifPresent(request -> run(request,
                resolve(request, ReviewEnricher.class), EnrichmentRunRecord.TriggerKind.REVIEW));
    }

    /// Resolves the single assembled enricher of `family` supporting `request`'s Intake Country, as the 0-or-1 list
    /// [#run] consumes.
    private List<OnboardingEnricher> resolve(OnboardingRequest request, Class<? extends OnboardingEnricher> family) {
        return enrichments.resolve(request.intakeCountry, family).map(List::of).orElseGet(List::of);
    }

    private void persistRunRecord(
            OnboardingRequest request,
            EnrichmentRunRecord.TriggerKind trigger,
            RunLedger ledger) {
        var outcomes = ledger.accumulators.values().stream().map(OutcomeAccumulator::toOutcome).toList();
        var record = new EnrichmentRunRecord();
        record.requestId = request.id;
        record.trigger = trigger;
        record.status = statusOf(ledger.conflict, outcomes);
        record.failureReason = joinedFailureSummary(ledger.conflict, outcomes);
        record.blockedWrites = ledger.blocked.isEmpty() ? null : toJson(ledger.blocked);
        record.enricherOutcomes = outcomes.isEmpty() ? null : toJson(outcomes);
        runRecords.persist(record);
    }

    /// Returns CONFLICT once a guard ended the run, else FAILED once any enricher failed, else SUCCEEDED.
    private static EnrichmentRunRecord.Status statusOf(@Nullable Conflict conflict, List<EnricherOutcome> outcomes) {
        if (conflict != null) {
            return EnrichmentRunRecord.Status.CONFLICT;
        }
        return outcomes.stream().anyMatch(outcome -> outcome.outcome() == EnricherOutcome.Outcome.FAILED)
                ? EnrichmentRunRecord.Status.FAILED
                : EnrichmentRunRecord.Status.SUCCEEDED;
    }

    /// Returns the conflict that ended the run followed by every failing enricher's own reason, joined, or null when
    /// neither happened.
    private static @Nullable String joinedFailureSummary(@Nullable Conflict conflict, List<EnricherOutcome> outcomes) {
        var conflictReason = conflict == null
                ? Stream.<String>empty()
                : Stream.of("guard conflict in step " + conflict.step() + " of " + conflict.enricher()
                        + " ended the run");
        var failureReasons = outcomes.stream().filter(outcome -> outcome.outcome() == EnricherOutcome.Outcome.FAILED)
                .map(outcome -> outcome.enricher() + ": " + outcome.failureReason());
        var summary = Stream.concat(conflictReason, failureReasons).collect(Collectors.joining("; "));
        return summary.isEmpty() ? null : summary;
    }

    /// The step whose guard verdict blocked a write, which ends the run (ADR-00032 §6).
    private record Conflict(String enricher, String step) {
    }

    /// The [EnrichmentView] the next step of a pass reads, built on first use and again after [#invalidate]. Building
    /// it on first use puts the build inside the step's failure handling, so an unreadable request fails that step.
    private static final class CurrentView {

        private final OnboardingRequest request;
        private @Nullable EnrichmentView view;

        private CurrentView(OnboardingRequest request) {
            this.request = request;
        }

        EnrichmentView get() {
            var current = view;
            if (current == null) {
                current = EnrichmentView.of(request);
                view = current;
            }
            return current;
        }

        /// Drops the view after the request changed, so the next step reads the change.
        void invalidate() {
            view = null;
        }
    }

    /// What one run gathers across its passes: the blocked writes, the per-enricher accumulators in resolved order, and
    /// the conflict that ended the run, if any.
    private static final class RunLedger {

        private final List<BlockedIdentifierWrite> blocked = new ArrayList<>();
        // Insertion-ordered so the persisted per-enricher outcomes keep the resolved order (submission before review).
        private final LinkedHashMap<String, OutcomeAccumulator> accumulators = new LinkedHashMap<>();
        private @Nullable Conflict conflict;

        /// Records a step verdict's blocked writes, each once although a later pass may propose it again. A
        /// [BlockedIdentifierWrite.Reason#COLLISION] marks that step as the run's conflict; a country or name block is
        /// only reported.
        void recordBlocked(List<BlockedIdentifierWrite> writes, String enricher, String step) {
            for (var write : writes) {
                if (!blocked.contains(write)) {
                    blocked.add(write);
                }
            }
            if (writes.stream()
                    .anyMatch(write -> write.reasonOrCollision() == BlockedIdentifierWrite.Reason.COLLISION)) {
                conflict = new Conflict(enricher, step);
            }
        }
    }

    private String toJson(List<?> report) {
        try {
            return objectMapper.writeValueAsString(report);
        } catch (JsonProcessingException impossible) {
            // Plain string and enum fields cannot fail to serialise; a failure here is a programming error.
            throw new IllegalStateException("Could not serialise the run report part " + report, impossible);
        }
    }

    /// Folds one enricher's results across the run's passes into a single [EnricherOutcome], carrying one
    /// [StepOutcome] per step that ran in the order the steps first ran.
    private static final class OutcomeAccumulator {

        private final String enricher;
        private final Fold overall = new Fold();
        private final LinkedHashMap<String, Fold> steps = new LinkedHashMap<>();
        private @Nullable String failedStep;

        OutcomeAccumulator(String enricher) {
            this.enricher = enricher;
        }

        void recordCompleted(String step, boolean empty) {
            overall.recordCompleted(empty);
            stepFold(step).recordCompleted(empty);
        }

        void recordTimedOut(String step) {
            overall.timedOut = true;
            stepFold(step).timedOut = true;
        }

        void recordFailure(String reason, String step) {
            overall.failureReason = reason;
            stepFold(step).failureReason = reason;
            failedStep = step;
        }

        EnricherOutcome toOutcome() {
            var stepOutcomes = steps.entrySet().stream()
                    .map(entry -> new StepOutcome(entry.getKey(), entry.getValue().outcome(),
                            entry.getValue().failureReason))
                    .toList();
            return switch (overall.outcome()) {
            case FAILED -> EnricherOutcome.failed(enricher, Objects.requireNonNull(overall.failureReason),
                    failedStep, stepOutcomes);
            case OK -> EnricherOutcome.ok(enricher, stepOutcomes);
            case TIMED_OUT -> EnricherOutcome.timedOut(enricher, stepOutcomes);
            case NOTHING_TO_RUN -> EnricherOutcome.nothingToRun(enricher, stepOutcomes);
            };
        }

        private Fold stepFold(String step) {
            return steps.computeIfAbsent(step, name -> new Fold());
        }
    }

    /// One enricher's or step's results folded across passes. Precedence, strongest first: FAILED if it ever threw, OK
    /// if any pass produced facts, TIMED_OUT if a bounded call timed out, else NOTHING_TO_RUN.
    private static final class Fold {

        private boolean produced;
        private boolean timedOut;
        private @Nullable String failureReason;

        void recordCompleted(boolean empty) {
            if (!empty) {
                produced = true;
            }
        }

        EnricherOutcome.Outcome outcome() {
            if (failureReason != null) {
                return EnricherOutcome.Outcome.FAILED;
            }
            if (produced) {
                return EnricherOutcome.Outcome.OK;
            }
            return timedOut ? EnricherOutcome.Outcome.TIMED_OUT : EnricherOutcome.Outcome.NOTHING_TO_RUN;
        }
    }
}
