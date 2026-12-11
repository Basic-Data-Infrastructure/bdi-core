package org.bdinetwork.asr.participant.internal.persistence;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import jakarta.transaction.Transactional;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.exceptions.ParticipantBusyException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.runtime.Startup;

/// A Panache repository for [Participant] rows, keyed by UUID. Created at startup, so an invalid
/// `asr.participant.lock-timeout` stops the application instead of the first lock.
@ApplicationScoped
@Startup
public class ParticipantRepository implements PanacheRepositoryBase<Participant, UUID> {

    private static final Logger log = Logger.getLogger(ParticipantRepository.class);

    /// Postgres's SQLSTATE for a lock not granted within `lock_timeout`.
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    /// How long [#findByIdForUpdate] waits for the participant's row lock before giving up (TDR-CORE-0063).
    @ConfigProperty(name = "asr.participant.lock-timeout", defaultValue = "PT10S")
    Duration lockTimeout = Duration.ofSeconds(10);

    /// Returns the non-deleted participant linked to the given Keycloak organization, of which there is at most one — a
    /// soft-deleted participant is excluded here too, matching [#listLive], so `/mine` never surfaces a row the admin
    /// list-all has already hidden.
    public Optional<Participant> findByKeycloakOrganizationId(UUID keycloakOrganizationId) {
        return find("keycloakOrganizationId = ?1 and deleted = false", keycloakOrganizationId).firstResultOptional();
    }

    /// Whether any participant holds an identifier with this exact URI, reached through the join-backed
    /// [Participant#legalEntityIdentifierJoins]. Filters on neither status nor soft-delete flag, so Active, Suspended
    /// and soft-deleted holders all count; other modules reach it through
    /// [org.bdinetwork.asr.participant.ParticipantService].
    public boolean isIdentifierHeld(IdentifierUri identifierUri) {
        return isIdentifierHeldByOtherThan(identifierUri, null);
    }

    /// Whether any participant other than `excludedParticipantId` holds an identifier with this exact URI, under the
    /// same rule as [#isIdentifierHeld]. `excludedParticipantId` may be null, for a check with no participant of its own
    /// to exclude.
    public boolean isIdentifierHeldByOtherThan(IdentifierUri identifierUri, @Nullable UUID excludedParticipantId) {
        return count("from Participant p join p.legalEntityIdentifierJoins j"
                + " where j.legalEntityIdentifier.identifierUri = ?1 and (?2 is null or p.id <> ?2)",
                identifierUri, excludedParticipantId) > 0;
    }

    /// Returns, for each identifier in `identifierUris` that a participant holds, the ids of the participants holding
    /// it, under the same rule as [#isIdentifierHeld], read in one statement.
    public Map<IdentifierUri, Set<UUID>> holdersOf(Collection<IdentifierUri> identifierUris) {
        var holders = new HashMap<IdentifierUri, Set<UUID>>();
        getEntityManager().createQuery(
                "select j.legalEntityIdentifier.identifierUri, p.id from Participant p join p.legalEntityIdentifierJoins j"
                        + " where j.legalEntityIdentifier.identifierUri in ?1",
                Object[].class).setParameter(1, identifierUris).getResultList()
                .forEach(row -> holders.computeIfAbsent((IdentifierUri) row[0], uri -> new HashSet<>())
                        .add((UUID) row[1]));
        return holders;
    }

    /// Returns the participant under a `PESSIMISTIC_WRITE` row lock, held until the transaction ends. The row is
    /// refreshed once the lock is granted, so an instance already in the persistence context shows the state committed
    /// when the lock was granted instead of the one read before waiting for it. The refresh reaches only the
    /// participant's collections that are already loaded; one loaded after this call (as [#findByIdForUpdate]'s callers
    /// read `systems`) is read under the lock anyway.
    ///
    /// @apiNote Call it before any other use of the participant's status or systems in the transaction. Pending changes
    ///          in the transaction are flushed first, so the refresh cannot discard them. A
    ///          [org.bdinetwork.asr.system.System] loaded before the call is not refreshed, so do not decide on its
    ///          mutable columns: load it after the call instead.
    /// @throws ParticipantBusyException when the lock is not granted within `asr.participant.lock-timeout`
    public Optional<Participant> findByIdForUpdate(UUID id) {
        Participant participant = findById(id);
        if (participant == null) {
            return Optional.empty();
        }
        EntityManager entityManager = getEntityManager();
        entityManager.flush();
        lockBounded(entityManager, participant);
        // Lock first, refresh second: a refresh cascades to the participant's systems, so refreshing under the lock mode
        // itself would read them before the wait for the lock and miss a system committed while it waited.
        entityManager.refresh(participant);
        return Optional.of(participant);
    }

    /// Takes the row lock, waiting at most [#lockTimeout]. The holder may be calling Keycloak, so an unbounded wait
    /// would let one slow call pin a request thread and a pooled connection per queued caller.
    ///
    /// @implNote The bound is set transaction-locally (`set_config(…, true)`) and, once the lock is granted, put back to
    ///           whatever this transaction had before, so later statements wait as they did, including under a bound an
    ///           enclosing caller set. On a lock failure Postgres aborts the transaction, so there is nothing to
    ///           restore. Only Postgres's lock timeout (SQLSTATE `55P03`) is the expected, retryable "busy": a deadlock
    ///           reaches here through the same exception types, but it is a lock-ordering defect, so it is rethrown and
    ///           surfaces as an error. The timeout is logged at DEBUG only: Hibernate already logs the SQL error, and
    ///           ordinary contention must not raise error alerts.
    private void lockBounded(EntityManager entityManager, Participant participant) {
        String previous = (String) entityManager.createNativeQuery("select current_setting('lock_timeout')")
                .getSingleResult();
        setLockTimeout(entityManager, lockTimeout.toMillis() + "ms");
        try {
            entityManager.lock(participant, LockModeType.PESSIMISTIC_WRITE);
        } catch (PessimisticLockException | LockTimeoutException e) {
            if (!LOCK_NOT_AVAILABLE.equals(sqlState(e))) {
                throw e;
            }
            log.debugf("Participant %s lock not granted within %s", participant.id, lockTimeout);
            throw new ParticipantBusyException(participant.id, e);
        }
        setLockTimeout(entityManager, previous);
    }

    /// Sets `lock_timeout` for the rest of this transaction.
    private static void setLockTimeout(EntityManager entityManager, String value) {
        entityManager.createNativeQuery("select set_config('lock_timeout', ?1, true)").setParameter(1, value)
                .getSingleResult();
    }

    /// The SQLSTATE of the first [SQLException] in `failure`'s cause chain, or null when there is none.
    private static @Nullable String sqlState(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
        }
        return null;
    }

    /// Only a bound Postgres enforces may start: zero would mean "wait forever", and a negative value or one above
    /// `lock_timeout`'s maximum ([Integer#MAX_VALUE] ms, about 24.8 days) would fail every lock.
    @PostConstruct
    void requireEnforceableLockTimeout() {
        if (lockTimeout.toMillis() < 1 || lockTimeout.toMillis() > Integer.MAX_VALUE) {
            throw new IllegalStateException("asr.participant.lock-timeout must be between 1 ms and "
                    + Integer.MAX_VALUE + " ms, was " + lockTimeout);
        }
    }

    /// Returns every non-deleted participant across every Keycloak organization, unfiltered by the caller's own
    /// membership — callers needing only their own organization's participants must filter separately. Ordered
    /// oldest-`createdAt`-first, matching the onboarding-requests admin list-all convention, so the back office's table
    /// has a stable, deterministic order across calls instead of incidental Postgres return order.
    public List<Participant> listLive() {
        return list("deleted = false ORDER BY createdAt ASC, id ASC");
    }

    /// The Keycloak organizations whose `legal_identifiers` attribute may still name the LEI under the retired
    /// `urn:bdi:legal-id:lei`, as Liquibase changeset `024-lei-scheme-iso6523-0199` listed them. Runs in its own
    /// transaction when the caller has none, so a startup task can call it.
    @Transactional
    public List<UUID> leiSchemeKeycloakPending() {
        List<?> rows = getEntityManager()
                .createNativeQuery("select keycloak_organization_id from lei_scheme_keycloak_pending")
                .getResultList();
        return rows.stream().map(UUID.class::cast).toList();
    }

    /// Takes `keycloakOrganizationId` off [#leiSchemeKeycloakPending], once its attribute names the LEI's new scheme.
    @Transactional
    public void leiSchemeKeycloakDone(UUID keycloakOrganizationId) {
        getEntityManager()
                .createNativeQuery("delete from lei_scheme_keycloak_pending where keycloak_organization_id = ?1")
                .setParameter(1, keycloakOrganizationId)
                .executeUpdate();
    }
}
