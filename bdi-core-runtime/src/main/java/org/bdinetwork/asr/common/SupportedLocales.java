package org.bdinetwork.asr.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/// The locales a user may choose: the full tags the portals offer (`en-GB`, …) and their bare languages (`en`, …).
///
/// @implNote The full tags are read from the classpath resource [#RESOURCE], which the application supplies: the same
///           list the portals offer from `@basic-data-infrastructure/core-ui`'s `src/i18n/supported-locales.json`.
public final class SupportedLocales {

    static final String RESOURCE = "i18n/supported-locales.json";

    private static final Set<String> TAGS = load();

    private SupportedLocales() {
    }

    /// Every accepted tag, full and bare, exactly as spelled.
    public static Set<String> tags() {
        return TAGS;
    }

    /// Whether `tag` is one of [#tags()], compared case-sensitively as the portals send it.
    public static boolean isSupported(String tag) {
        return TAGS.contains(tag);
    }

    private static Set<String> load() {
        // The context loader, not this class's: the application supplies the resource, and this class's loader can be
        // one that sees only Core's jar, as in a Quarkus test or dev-mode run against the published artifact.
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        ClassLoader loader = context != null ? context : SupportedLocales.class.getClassLoader();
        try (InputStream source = loader.getResourceAsStream(RESOURCE)) {
            if (source == null) {
                throw new IllegalStateException(RESOURCE + " is not on the classpath; the application must supply it");
            }
            List<String> fullTags = new ObjectMapper().readValue(source, new TypeReference<>() {
            });
            var tags = new LinkedHashSet<>(fullTags);
            fullTags.forEach(tag -> tags.add(Locale.forLanguageTag(tag).getLanguage()));
            return Set.copyOf(tags);
        } catch (IOException unreadable) {
            throw new UncheckedIOException("cannot read " + RESOURCE, unreadable);
        }
    }
}
