package org.bdinetwork.asr.common;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/// Compares company names the way a register would recognise them: case, diacritics, punctuation and spacing do not
/// tell two names apart, and a legal form one side leaves out does not either.
///
/// @apiNote `"Acme"`, `"ACME BV"`, `"Acme B.V."` and `"B.V. Acme"` name the same company, since a human-typed intake
///          name often drops or moves the legal form, and so do `"Acme NV"` and `"Acme SA"`, one Belgian form in two
///          languages; `"Acme B.V."` and `"Acme N.V."` do not, because two legal forms name two legal entities.
///          Reordered or reworded names never compare equal.
public final class CompanyNames {

    /// Legal forms of the countries onboarded (NL, BE, DE) and common foreign ones, written without punctuation.
    private static final Set<String> LEGAL_FORMS = Set.of("bv", "nv", "vof", "cv", "bvba", "cvba", "srl", "sprl", "sa",
            "scrl", "asbl", "vzw", "gmbh", "ag", "kg", "ug", "ohg", "se", "ltd", "plc", "llc", "inc", "sarl", "sas");

    /// Dutch legal forms, the only ones also typed with spaced initials (`B. V.`, `V. O. F.`) or written in front of
    /// the name (`N.V. Nederlandsche Spoorwegen`); a leading `AG` or `SA` is part of the name, as in `AG Insurance`.
    private static final Set<String> SPACED_LEGAL_FORMS = Set.of("bv", "nv", "cv", "vof");

    /// Belgian legal forms each have a Dutch and a French abbreviation for one and the same form; the French one maps
    /// to the Dutch.
    private static final Map<String, String> SAME_LEGAL_FORM = Map.of("sa", "nv", "srl", "bv", "sprl", "bvba", "asbl",
            "vzw", "scrl", "cvba");

    /// "In oprichting" (in formation), a suffix that follows a legal form and does not change the company.
    private static final String IN_FORMATION = "io";

    private CompanyNames() {
    }

    /// Returns `name` as a [ComparableName].
    public static ComparableName of(String name) {
        var withoutDiacritics = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        var plain = withoutDiacritics.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\s]", "").strip();
        if (plain.isEmpty()) {
            return new ComparableName("", "");
        }
        var words = new ArrayList<>(Arrays.asList(plain.split("\\s+")));
        var legalForm = takeLegalForm(words);
        if (legalForm.isEmpty()) {
            legalForm = takeLeadingLegalForm(words);
        }
        return new ComparableName(String.join(" ", words), SAME_LEGAL_FORM.getOrDefault(legalForm, legalForm));
    }

    /// Removes the trailing legal form from `words`, with an "i.o." after it, while at least one other word remains.
    ///
    /// @return the legal form, empty when the name ends in none
    private static String takeLegalForm(List<String> words) {
        if (words.size() > 2 && words.getLast().equals(IN_FORMATION)) {
            var withoutSuffix = new ArrayList<>(words.subList(0, words.size() - 1));
            var form = takeLegalForm(withoutSuffix);
            if (!form.isEmpty()) {
                words.clear();
                words.addAll(withoutSuffix);
                return form;
            }
        }
        for (int length = 3; length >= 2; length--) {
            if (words.size() > length) {
                var tail = words.subList(words.size() - length, words.size());
                var joined = String.join("", tail);
                if (tail.stream().allMatch(word -> word.length() == 1) && SPACED_LEGAL_FORMS.contains(joined)) {
                    tail.clear();
                    return joined;
                }
            }
        }
        if (words.size() > 1 && LEGAL_FORMS.contains(words.getLast())) {
            return words.removeLast();
        }
        return "";
    }

    /// Removes a leading legal form from `words` (`N.V. Nederlandsche Spoorwegen`), while at least one other word
    /// remains.
    ///
    /// @return the legal form, empty when the name starts with none
    private static String takeLeadingLegalForm(List<String> words) {
        for (int length = 3; length >= 2; length--) {
            if (words.size() > length) {
                var head = words.subList(0, length);
                var joined = String.join("", head);
                if (head.stream().allMatch(word -> word.length() == 1) && SPACED_LEGAL_FORMS.contains(joined)) {
                    head.clear();
                    return joined;
                }
            }
        }
        if (words.size() > 1 && SPACED_LEGAL_FORMS.contains(words.getFirst())) {
            return words.removeFirst();
        }
        return "";
    }

    /// A company name split for comparison into its core name and its legal form, leading or trailing.
    ///
    /// @param core      the name without its legal form: lower-cased, without diacritics or punctuation, single-spaced;
    ///                  empty only for a name with no letters or digits
    /// @param legalForm the legal form without punctuation (`bv`), the Dutch one for a Belgian French abbreviation (`sa`
    ///                  → `nv`); empty when the name carries none
    public record ComparableName(String core, String legalForm) {

        /// Returns whether `other` names the same company: the same non-empty core, and the same legal form unless one
        /// side gives none.
        public boolean sameCompanyAs(String other) {
            var that = of(other);
            return !core.isEmpty() && core.equals(that.core)
                    && (legalForm.isEmpty() || that.legalForm.isEmpty() || legalForm.equals(that.legalForm));
        }
    }
}
