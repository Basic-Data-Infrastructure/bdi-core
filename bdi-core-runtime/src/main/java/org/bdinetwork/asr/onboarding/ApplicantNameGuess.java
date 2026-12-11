package org.bdinetwork.asr.onboarding;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/// The first and last name a newly created applicant account starts with: split from the name an administrator entered
/// ([#fromEnteredName]) when there is one, otherwise guessed from the email address ([#guess]). Pure functions with no
/// framework dependency. The guess is deliberately weak, since the applicant edits it at activation; it is only a
/// friendlier starting point than the raw address. An entered name is sanitised but kept in the case it was typed in.
///
/// @apiNote The sanitisation pattern mirrors Keycloak's `person-name-prohibited-characters` validator
///          (`^[^<>&"\v$%!#?§;*~/\\|^=\[\]{}()\p{Cntrl}]+$`) so a guessed name is never rejected when it is written back
///          as a Keycloak user attribute.
/// @param firstName the guessed first name, empty when the local part carries no separate first-name segment or
///                  sanitises to blank
/// @param lastName  the guessed last name, empty only when the whole local part sanitises to blank
public record ApplicantNameGuess(Optional<String> firstName, Optional<String> lastName) {

    /// The characters `person-name-prohibited-characters` rejects, stripped before a guessed segment is used.
    private static final Pattern PROHIBITED_CHARACTERS = Pattern
            .compile("[<>&\"\\v$%!#?§;*~/\\\\|^=\\[\\]{}()\\p{Cntrl}]");

    /// Lowercase name particles that belong to the last name; a token is matched case-insensitively, so "Van" and "van"
    /// both start a last name, and the token keeps the case it was typed in.
    private static final Set<String> PARTICLES = Set.of("van", "von", "de", "den", "der", "ter", "ten", "te", "het",
            "'t", "zu", "zur", "zum", "und", "la", "le", "du", "di", "da");

    private static final ApplicantNameGuess ABSENT = new ApplicantNameGuess(Optional.empty(), Optional.empty());

    /// Guesses a name from `email`'s local part (the segment before `@`), splitting on `.` into a first-name segment
    /// and one or more last-name segments, dropping a `+`-tagged suffix, and sanitising each segment for Keycloak.
    ///
    /// @param email the applicant's email address; an address with no `@` is treated as a bare local part rather than
    ///              throwing
    /// @return the guessed name; both fields empty when the local part is blank or sanitises to nothing
    public static ApplicantNameGuess guess(String email) {
        if (email == null || email.isBlank()) {
            return ABSENT;
        }
        var atIndex = email.indexOf('@');
        var localPart = atIndex >= 0 ? email.substring(0, atIndex) : email;

        var plusIndex = localPart.indexOf('+');
        if (plusIndex >= 0) {
            localPart = localPart.substring(0, plusIndex);
        }

        var segments = localPart.split("\\.");
        if (segments.length == 0) {
            return ABSENT;
        }
        if (segments.length == 1) {
            var lastName = capitalize(sanitize(segments[0]));
            return new ApplicantNameGuess(Optional.empty(), lastName);
        }

        var firstName = capitalize(sanitize(segments[0]));
        var lastName = capitalize(Arrays.stream(segments, 1, segments.length)
                .map(ApplicantNameGuess::sanitize)
                .filter(segment -> !segment.isBlank())
                .reduce((a, b) -> a + " " + b)
                .orElse(""));
        return new ApplicantNameGuess(firstName, lastName);
    }

    /// Names an account from the name an administrator entered for the applicant. The last name starts at the first
    /// token after the first that is a Dutch, Belgian or German name particle ([#PARTICLES], matched case-insensitively)
    /// and runs to the end; with no such token the last whitespace-separated token alone is the last name. Everything
    /// before is the first name, so "Jan van der Berg" is first "Jan", last "van der Berg" and "Anna Maria Jansen" is
    /// first "Anna Maria", last "Jansen". A name that is only a particle plus surname ("van Dam") has no first name. A
    /// name that is absent, blank, equal to `email` (a placeholder the intake form fell back to) or sanitises to blank
    /// falls back to [#guess(String)].
    ///
    /// @param enteredName the name entered for the applicant, if any
    /// @param email       the applicant's email address
    /// @return the name to give a newly created account
    public static ApplicantNameGuess fromEnteredName(@Nullable String enteredName, String email) {
        if (enteredName == null || enteredName.isBlank() || enteredName.equals(email)) {
            return guess(email);
        }
        var tokens = sanitize(enteredName).trim().split("\\s+");
        if (tokens.length == 0 || tokens[0].isBlank()) {
            return guess(email);
        }
        var lastNameStart = tokens.length - 1;
        for (var i = 1; i < tokens.length; i++) {
            if (isParticle(tokens[i])) {
                lastNameStart = i;
                break;
            }
        }
        // A leading particle ("van Dam") is the start of the last name already: there is no first name to split off.
        if (isParticle(tokens[0])) {
            lastNameStart = 0;
        }
        var lastName = Optional.of(String.join(" ", Arrays.copyOfRange(tokens, lastNameStart, tokens.length)));
        var firstName = lastNameStart == 0 ? Optional.<String>empty()
                : Optional.of(String.join(" ", Arrays.copyOf(tokens, lastNameStart)));
        return new ApplicantNameGuess(firstName, lastName);
    }

    /// Names an account from separately entered first and last names. Both are sanitised like any entered name; when
    /// either is absent or sanitises to blank the account is named by [#fromEnteredName] from `enteredName` instead.
    ///
    /// @param firstName   the separately entered first name, if any
    /// @param lastName    the separately entered last name, if any
    /// @param enteredName the joined display name, used for the fallback
    /// @param email       the applicant's email address
    /// @return the name to give a newly created account
    public static ApplicantNameGuess fromSeparateNames(
            @Nullable String firstName,
            @Nullable String lastName,
            @Nullable String enteredName,
            String email) {
        var first = firstName == null ? "" : sanitize(firstName).trim();
        var last = lastName == null ? "" : sanitize(lastName).trim();
        if (first.isEmpty() || last.isEmpty()) {
            return fromEnteredName(enteredName, email);
        }
        return new ApplicantNameGuess(Optional.of(first), Optional.of(last));
    }

    /// Composes a single display name from the guessed segments, for callers that store one name field rather than
    /// separate first/last attributes.
    ///
    /// @return `"<firstName> <lastName>"`, just the last name when no first name was guessed, or empty when neither was
    public Optional<String> displayName() {
        if (firstName.isEmpty() && lastName.isEmpty()) {
            return Optional.empty();
        }
        if (firstName.isEmpty()) {
            return lastName;
        }
        if (lastName.isEmpty()) {
            return firstName;
        }
        return Optional.of(firstName.get() + " " + lastName.get());
    }

    private static boolean isParticle(String token) {
        return PARTICLES.contains(token.toLowerCase(Locale.ROOT));
    }

    private static String sanitize(String segment) {
        return PROHIBITED_CHARACTERS.matcher(segment).replaceAll("");
    }

    private static Optional<String> capitalize(String segment) {
        if (segment == null || segment.isBlank()) {
            return Optional.empty();
        }
        // Each segment may itself already contain spaces (a joined last name); capitalise every word within it.
        var words = segment.split(" ");
        var result = new StringBuilder();
        for (var word : words) {
            if (word.isBlank()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append(' ');
            }
            result.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                result.append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return result.isEmpty() ? Optional.empty() : Optional.of(result.toString());
    }
}
