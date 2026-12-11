package org.bdinetwork.asr.attribute.internal;

import java.util.HashMap;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.EvidenceDetailsSPI;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.internal.persistence.RegisterExtractRepository;

/// Reads the register-extract satellite as the details of a `RegisterExtract` evidence row. The admin review screen
/// renders what the register answered when it was asked: official name, main-establishment address, and registration
/// end date.
@ApplicationScoped
class RegisterExtractDetailsProvider implements EvidenceDetailsSPI {

    private final RegisterExtractRepository repository;

    RegisterExtractDetailsProvider(RegisterExtractRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean supports(String type) {
        return EvidenceTypes.REGISTER_EXTRACT.equals(type);
    }

    @Override
    public Map<String, Object> getDetails(Evidence evidence) {
        var details = new HashMap<String, Object>();
        repository.findByEvidence(evidence).ifPresent(extract -> {
            details.put("registrationNumber", extract.registrationNumber);
            details.put("officialName", extract.officialName);
            details.put("statutoryName", extract.statutoryName);
            details.put("legalForm", extract.legalForm);
            details.put("establishmentNumber", extract.establishmentNumber);
            details.put("address", extract.address);
            details.put("registrationStartDate",
                    extract.registrationStartDate == null ? null : extract.registrationStartDate.toString());
            details.put("registrationEndDate",
                    extract.registrationEndDate == null ? null : extract.registrationEndDate.toString());
            // The further multilingual register names (Belgian denominations), newline-joined. The admin needs these
            // to see why register.name-match accepted a name differing from official_name.
            details.put("alternativeNames", extract.alternativeNames);
        });
        return details;
    }
}
