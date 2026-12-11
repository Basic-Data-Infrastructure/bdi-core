package org.bdinetwork.asr.governance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.NewDocument;
import org.bdinetwork.asr.document.dto.DocumentResp;
import org.bdinetwork.asr.governance.dto.TermsAndConditionsResp;
import org.bdinetwork.asr.governance.entity.TermsAndConditions;
import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;
import org.bdinetwork.asr.governance.exceptions.DuplicateTermsAndConditionsVersionException;
import org.bdinetwork.asr.governance.exceptions.TermsAndConditionsInvalidUploadException;
import org.bdinetwork.asr.governance.exceptions.TermsAndConditionsUnsupportedMediaTypeException;
import org.bdinetwork.asr.governance.exceptions.TermsAndConditionsVersionNotFoundException;
import org.bdinetwork.asr.governance.internal.persistence.TermsAndConditionsRepository;
import org.bdinetwork.asr.governance.internal.persistence.TermsAndConditionsSignatureRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.multipart.FileUpload;

/// The governance module's seam over Terms and Conditions versions: lists them, reads the current one, creates a
/// version from an uploaded PDF, renames one, and moves the current marker. At most one version is current at a time.
@ApplicationScoped
public class TermsAndConditionsService {

    private static final Logger log = Logger.getLogger(TermsAndConditionsService.class);
    /// The locale a lookup or upload falls back to when the caller specifies none.
    private static final String DEFAULT_LOCALE = "en";
    private static final String PDF_MIME_TYPE = "application/pdf";
    private static final byte[] PDF_MAGIC_BYTES = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    /// The database backstop index (see changelog 034) that this service's flush-time catch translates to a 409; any
    /// other constraint violation at flush is a genuine unhandled failure and is left to surface as a 500.
    private static final String VERSION_LOCALE_UNIQUE_INDEX = "idx_terms_and_conditions_version_locale_unique";

    private final TermsAndConditionsRepository repository;
    private final TermsAndConditionsSignatureRepository signatureRepository;
    private final DocumentService documentService;

    TermsAndConditionsService(
            TermsAndConditionsRepository repository,
            TermsAndConditionsSignatureRepository signatureRepository,
            DocumentService documentService) {
        this.repository = repository;
        this.signatureRepository = signatureRepository;
        this.documentService = documentService;
    }

    @Transactional
    public TermsAndConditionsResp findCurrent(String locale) {
        return findCurrentForLocale(locale != null ? locale : DEFAULT_LOCALE).map(this::toResp)
                .orElseThrow(
                        () -> new TermsAndConditionsVersionNotFoundException("No current Terms and Conditions found"));
    }

    /// Resolves the current Terms and Conditions version for an applicant locale: an exact match first, then the base
    /// language, then English. The seam onboarding uses to find the version it must sign, so the fallback rule lives
    /// here once instead of being restated at each caller.
    ///
    /// @implNote An applicant locale is stored as the full tag the browser sent (`nl-NL`), while every Terms and
    ///           Conditions row carries a base-language locale (`nl`), so the middle step matters: without it, a Dutch
    ///           signature would link the English row instead of the one the applicant actually read.
    @Transactional
    public Optional<TermsAndConditions> findCurrentForLocale(String locale) {
        var targetLocale = locale != null ? locale : DEFAULT_LOCALE;
        var result = repository.findCurrent(targetLocale);

        // If 'nl-NL' yielded nothing, try 'nl' (the seed format) before falling back to DEFAULT_LOCALE.
        if (result.isEmpty() && targetLocale.contains("-")) {
            result = repository.findCurrent(targetLocale.split("-")[0]);
        }

        return result.or(() -> repository.findCurrent(DEFAULT_LOCALE));
    }

    /// Signs `termsAndConditions` for `actor`, persisting the [TermsAndConditionsSignature]. The write half of the seam
    /// that pairs with [#findCurrentForLocale]: onboarding resolves the version to sign, then hands it back here rather
    /// than reaching the signature repository itself.
    @Transactional
    public TermsAndConditionsSignature sign(TermsAndConditions termsAndConditions, Actor actor) {
        var signature = new TermsAndConditionsSignature();
        signature.termsAndConditions = termsAndConditions;
        signature.signerUserId = actor.sub();
        signature.createdBy = actor.sub();
        signatureRepository.persist(signature);
        return signature;
    }

    @Transactional
    public List<TermsAndConditionsResp> findAll() {
        var list = repository.find("from TermsAndConditions tc where tc.deleted = false order by tc.createdAt desc")
                .list();
        return list.stream().map(this::toResp).toList();
    }

    @Transactional
    public TermsAndConditionsResp create(Actor actor, String version, String locale, FileUpload file) {
        if (file == null) {
            throw new TermsAndConditionsInvalidUploadException("Missing required PDF file");
        }

        if (file.uploadedFile() == null) {
            log.error("FileUpload.uploadedFile() is null for " + file.fileName());
            throw new TermsAndConditionsInvalidUploadException("Uploaded file not stored on disk");
        }

        var declaredType = normalizeContentType(file.contentType());
        if (!PDF_MIME_TYPE.equals(declaredType)) {
            throw new TermsAndConditionsUnsupportedMediaTypeException(
                    "Terms and Conditions uploads must be '%s', got '%s'".formatted(PDF_MIME_TYPE, file.contentType()));
        }

        var targetLocale = locale != null ? locale : DEFAULT_LOCALE;
        if (repository.existsByVersionAndLocale(version, targetLocale)) {
            throw duplicateVersionException(version, targetLocale);
        }

        try {
            if (!startsWithPdfMagicBytes(file.uploadedFile())) {
                throw new TermsAndConditionsUnsupportedMediaTypeException(
                        "Uploaded file's content does not start with the PDF signature '%PDF-'");
            }
        } catch (IOException e) {
            throw new TermsAndConditionsInvalidUploadException("Could not read uploaded file");
        }

        try (InputStream is = Files.newInputStream(file.uploadedFile())) {
            // Terms and Conditions are always PDFs, so the MIME type is set explicitly rather than taken from the
            // upload, whose declared content type was already checked above.
            var doc = documentService.store(new CallerContext(actor.sub(), Collections.emptySet()),
                    new NewDocument(DocumentTypes.TERMS_AND_CONDITIONS, PDF_MIME_TYPE, file.fileName(), null), is);

            var tc = new TermsAndConditions();
            tc.version = version;
            tc.locale = targetLocale;
            tc.documentId = doc.id();
            tc.isCurrent = false; // New versions are not current by default
            tc.createdBy = actor.sub();
            // Flushed eagerly (rather than left to commit time) so a race against another uploader for the same
            // (version, locale) surfaces here as the unique index's constraint violation, which is caught below and
            // mapped to the same 409 the pre-check above already gives the non-racing case. The @Transactional
            // method then rolls the whole transaction back, so the document stored just above is not persisted either.
            try {
                repository.persistAndFlush(tc);
            } catch (PersistenceException e) {
                if (violatesVersionLocaleUniqueIndex(e)) {
                    throw duplicateVersionException(version, targetLocale);
                }
                throw e;
            }
            return TermsAndConditionsResp.from(tc, doc.fileName());
        } catch (IOException e) {
            throw new TermsAndConditionsInvalidUploadException("Could not read uploaded file");
        }
    }

    /// Builds the 409 [DuplicateTermsAndConditionsVersionException] for a (version, locale) pair, the single message
    /// factory both `create()`'s pre-check/flush-time catch and `update()`'s flush-time catch throw through, so the two
    /// paths cannot drift onto different wording for the same conflict.
    private static DuplicateTermsAndConditionsVersionException duplicateVersionException(
            String version,
            String locale) {
        return new DuplicateTermsAndConditionsVersionException(
                "Terms and Conditions version '%s' already exists for locale '%s'".formatted(version, locale));
    }

    /// Tells whether a flush-time [PersistenceException] came from the (version, locale) unique index, as opposed to
    /// any other constraint the flush could violate.
    private static boolean violatesVersionLocaleUniqueIndex(PersistenceException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException cve
                    && VERSION_LOCALE_UNIQUE_INDEX.equals(cve.getConstraintName())) {
                return true;
            }
            // Some Hibernate dialects or Postgres versions don't extract the constraint name into the
            // [ConstraintViolationException]; the message backstop ensures they still map to a 409.
            if (cause.getMessage() != null && cause.getMessage().contains(VERSION_LOCALE_UNIQUE_INDEX)) {
                return true;
            }
        }
        return false;
    }

    /// Normalizes an upload's declared content type for comparison: strips any `;charset=...` parameter, trims and
    /// lower-cases. A null content type normalizes to the empty string, which matches no allowed type.
    private static String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        return (semicolon == -1 ? contentType : contentType.substring(0, semicolon)).trim()
                .toLowerCase(Locale.ROOT);
    }

    /// Sniffs the PDF magic bytes (`%PDF-`) at the start of the uploaded file, so a file merely labelled
    /// `application/pdf` but carrying different content is still rejected.
    private static boolean startsWithPdfMagicBytes(Path uploadedFile) throws IOException {
        try (InputStream is = Files.newInputStream(uploadedFile)) {
            var header = is.readNBytes(PDF_MAGIC_BYTES.length);
            return Arrays.equals(header, PDF_MAGIC_BYTES);
        }
    }

    @Transactional
    public TermsAndConditionsResp update(UUID id, String version) {
        var tc = repository.findByIdOptional(id).filter(t -> !t.deleted)
                .orElseThrow(() -> new TermsAndConditionsVersionNotFoundException("T&C version not found"));

        if (version.equals(tc.version)) {
            return toResp(tc);
        }

        if (repository.existsByVersionAndLocale(version, tc.locale)) {
            throw duplicateVersionException(version, tc.locale);
        }

        tc.version = version;
        // Flushed eagerly, the same reason create() flushes eagerly: a rename onto an existing (version, locale)
        // pair must surface here as the unique index's constraint violation, caught below and mapped to the same 409
        // create() gives, rather than reaching commit time and surfacing as an unhandled 500.
        try {
            repository.flush();
        } catch (PersistenceException e) {
            if (violatesVersionLocaleUniqueIndex(e)) {
                throw duplicateVersionException(version, tc.locale);
            }
            throw e;
        }
        return toResp(tc);
    }

    @Transactional
    public void setCurrent(UUID id) {
        var tc = repository.findByIdOptional(id).filter(t -> !t.deleted)
                .orElseThrow(() -> new TermsAndConditionsVersionNotFoundException("T&C version not found"));

        if (tc.isCurrent) {
            return;
        }

        // Deactivate existing current version for this locale
        repository.update("isCurrent = false where locale = ?1 and isCurrent = true and deleted = false", tc.locale);

        // Activate new version
        tc.isCurrent = true;
    }

    /// Returns the original file name of the document holding `termsAndConditions`' text, resolved through the
    /// [DocumentService] seam, since the row carries only the document id.
    ///
    /// @implNote The foreign key guarantees the document row, so the file name is blank only when the document was
    ///           hard-removed out-of-band.
    @Transactional
    public String fileName(TermsAndConditions termsAndConditions) {
        return documentService.find(termsAndConditions.documentId).map(DocumentResp::fileName).orElse("");
    }

    private TermsAndConditionsResp toResp(TermsAndConditions tc) {
        return TermsAndConditionsResp.from(tc, fileName(tc));
    }
}
