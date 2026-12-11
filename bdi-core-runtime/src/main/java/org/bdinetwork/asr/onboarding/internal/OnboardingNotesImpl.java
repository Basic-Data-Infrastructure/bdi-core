package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.onboarding.OnboardingNotes;
import org.bdinetwork.asr.onboarding.dto.OnboardingNoteResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingNote;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingNoteRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.jboss.logging.Logger;

import io.quarkus.narayana.jta.QuarkusTransaction;

/// Default [OnboardingNotes]: a thin, transactional shell over [OnboardingNoteRepository], resolving the owning request
/// through [OnboardingRequestRepository] so an unknown or soft-deleted request answers 404 exactly like every other
/// onboarding verb.
///
/// @implNote Authors are named after the transaction ends, never inside it: naming one may call the identity provider,
///           and a slow one must not hold a database connection or the new note's row locks while it answers.
@ApplicationScoped
public class OnboardingNotesImpl implements OnboardingNotes {

    private static final Logger LOG = Logger.getLogger(OnboardingNotesImpl.class);

    private final OnboardingRequestRepository requests;
    private final OnboardingNoteRepository notes;
    private final IdentityResolver identities;

    public OnboardingNotesImpl(
            OnboardingRequestRepository requests,
            OnboardingNoteRepository notes,
            IdentityResolver identities) {
        this.requests = requests;
        this.notes = notes;
        this.identities = identities;
    }

    @Override
    public List<OnboardingNoteResp> listNotes(UUID requestId) {
        var listed = QuarkusTransaction.joiningExisting().call(() -> {
            load(requestId);
            return notes.listByRequestNewestFirst(requestId);
        });
        // One lookup per author, not per note: a failed lookup is not cached, so per-note lookups would wait out an
        // unreachable identity provider's timeout once for every note.
        Map<UUID, ResolvedName> names = listed.stream().map(OnboardingNotesImpl::authorOf).distinct()
                .collect(Collectors.toMap(Function.identity(), identities::resolve));
        return listed.stream().map(note -> toResp(note,
                Objects.requireNonNull(names.get(authorOf(note)), "every author was resolved above"))).toList();
    }

    @Override
    public OnboardingNoteResp addNote(UUID requestId, Actor actor, String text) {
        Objects.requireNonNull(actor, "actor must not be null");
        var note = QuarkusTransaction.joiningExisting().call(() -> {
            var created = new OnboardingNote();
            created.onboardingRequest = load(requestId);
            created.text = text;
            created.createdBy = actor.sub();
            // Flushed, not merely persisted: createdAt is a @CreationTimestamp BEFORE_EXECUTION generator, populated
            // on the entity only once the insert actually runs — the response needs it right away.
            notes.persistAndFlush(created);
            return created;
        });
        return toResp(note, nameOfSavedAuthor(authorOf(note)));
    }

    /// The note is already committed when its author is named, so a failed lookup must not turn the save into an error:
    /// the admin would retry, and the note would be saved twice. Such an author reads as unavailable, which the next
    /// read of the notes names again.
    private ResolvedName nameOfSavedAuthor(UUID author) {
        try {
            return identities.resolve(author);
        } catch (RuntimeException e) {
            LOG.warnf(e, "Could not name the author %s of a saved note; answering with the name unavailable", author);
            return ResolvedName.unavailable();
        }
    }

    private OnboardingRequest load(UUID requestId) {
        return requests.findByIdOptional(requestId).filter(request -> !request.deleted)
                .orElseThrow(() -> new NotFoundException("No onboarding request with id " + requestId));
    }

    /// MetaEntity#createdBy is @Nullable in general, but addNote always sets it before persisting: a note without its
    /// author is a bug, not a representable state.
    private static UUID authorOf(OnboardingNote note) {
        return Objects.requireNonNull(note.createdBy, "a persisted note always carries its author");
    }

    private static OnboardingNoteResp toResp(OnboardingNote note, ResolvedName author) {
        return OnboardingNoteResp.of(note.id, authorOf(note), author, note.text, note.createdAt);
    }
}
