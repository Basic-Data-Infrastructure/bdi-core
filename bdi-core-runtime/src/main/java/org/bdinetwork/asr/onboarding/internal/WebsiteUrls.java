package org.bdinetwork.asr.onboarding.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/// The one rule for what a stored website is: empty, or an absolute `http`/`https` URL that names a host. A value typed
/// without a scheme (`www.example.nl`, `example.nl/path`, `//example.nl`, `example.nl:8080`) is completed with
/// `https://`; every other scheme — `javascript:`, `data:`, `vbscript:`, `ftp:` — is refused, so a stored website can be
/// rendered as a link without becoming a script link.
///
/// @implNote [URI] parses strictly (whitespace is a syntax error) and yields no authority for `https:///path` or
///           `http:example.com`, so requiring an authority also refuses the opaque and authority-less forms a scheme
///           check alone would pass. The authority, not [URI#getHost()], is what is required: `getHost()` is null for
///           any non-ASCII (internationalised) or underscore host such as `https://bücher.de`, which is a real website.
///           [URI] also reads `example.nl:8080` as the scheme `example.nl` with the opaque part `8080`; a "scheme"
///           followed by nothing but a port is therefore taken to be a host, and the value is completed like any other
///           scheme-less one.
final class WebsiteUrls {

    private static final Set<String> WEB_SCHEMES = Set.of("http", "https");
    private static final String COMPLETING_SCHEME = "https:";
    /// A scheme-specific part that is only a port: digits up to the first `/`, `?` or the end.
    private static final Pattern PORT_ONLY = Pattern.compile("\\d+(?:[/?].*)?", Pattern.DOTALL);

    private WebsiteUrls() {
    }

    /// Returns the website as it is stored: null and empty unchanged, a scheme-less value completed with `https://`, an
    /// `http`/`https` URL as typed.
    ///
    /// @throws IllegalArgumentException when the value is not a website. A scheme-less value must have an authority
    ///                                  containing a dot, so a lone word such as `foo` is refused rather than completed.
    ///                                  The authority includes any userinfo, so a dot there counts too.
    static @Nullable String normalise(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        URI typed = parse(value);
        if (typed.getScheme() != null && !isHostAndPort(typed)) {
            requireWebUrl(typed, value);
            return value;
        }
        String completed = COMPLETING_SCHEME + (value.startsWith("//") ? value : "//" + value);
        if (!requireWebUrl(parse(completed), value).contains(".")) {
            throw notAWebsite(value);
        }
        return completed;
    }

    /// @return whether the parsed "scheme" is really a host followed by a port, as in `example.nl:8080/path`
    private static boolean isHostAndPort(URI typed) {
        return PORT_ONLY.matcher(typed.getRawSchemeSpecificPart()).matches();
    }

    private static URI parse(String value) {
        try {
            return new URI(value);
        } catch (URISyntaxException notAUri) {
            throw notAWebsite(value);
        }
    }

    /// @return the URL's authority, once the URL is known to be `http`/`https` with a non-blank authority
    private static String requireWebUrl(URI uri, String value) {
        String authority = uri.getRawAuthority();
        if (!WEB_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT)) || authority == null
                || authority.isBlank()) {
            throw notAWebsite(value);
        }
        return authority;
    }

    private static IllegalArgumentException notAWebsite(String value) {
        return new IllegalArgumentException("Not a website: " + value);
    }
}
