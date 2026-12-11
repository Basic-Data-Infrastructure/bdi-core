package org.bdinetwork.asr.common;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/// Builds RFC 6266 `Content-Disposition` header values for a stored, user-supplied file name.
///
/// Every value carries two parameters: a quoted ASCII `filename` for clients that ignore extended parameters, and an RFC
/// 8187 `filename*=UTF-8''…` with the exact name for those that read it. Control characters, CR and LF among them, are
/// removed from both, so a stored name can never end the header or start another one.
public final class ContentDispositions {

    private static final String EMPTY_NAME_FALLBACK = "download";
    private static final HexFormat UPPER_HEX = HexFormat.of().withUpperCase();

    private ContentDispositions() {
    }

    /// A value that asks the browser to show the file in the page, under `fileName` when saved.
    public static String inline(String fileName) {
        return format("inline", fileName);
    }

    /// A value that asks the browser to save the file as `fileName`.
    public static String attachment(String fileName) {
        return format("attachment", fileName);
    }

    private static String format(String dispositionType, String fileName) {
        var name = fileName.replaceAll("\\p{Cntrl}", "");
        if (name.isEmpty()) {
            name = EMPTY_NAME_FALLBACK;
        }
        return dispositionType + "; filename=\"" + asciiFallback(name) + "\"; filename*=UTF-8''" + percentEncode(name);
    }

    /// Keeps printable ASCII and replaces everything else with `_`, including `"` and `\`, which would end or escape
    /// the quoted string, `;`, which naive parsers split parameters on, and `%`, which some browsers percent-decode in a
    /// plain `filename`.
    private static String asciiFallback(String name) {
        var fallback = new StringBuilder(name.length());
        name.codePoints().forEach(c -> fallback.append(isSafeInQuotedFallback(c) ? (char) c : '_'));
        return fallback.toString();
    }

    private static boolean isSafeInQuotedFallback(int c) {
        return c >= 0x20 && c <= 0x7E && c != '"' && c != '\\' && c != ';' && c != '%';
    }

    /// Percent-encodes the UTF-8 bytes of `name`, leaving only RFC 8187 `attr-char`s literal; `+` is encoded too so the
    /// value decodes the same under form-style decoders, which read a literal `+` as a space.
    private static String percentEncode(String name) {
        var encoded = new StringBuilder();
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if (isLiteralAttrChar(c)) {
                encoded.append((char) c);
            } else {
                encoded.append('%').append(UPPER_HEX.toHexDigits(b));
            }
        }
        return encoded.toString();
    }

    private static boolean isLiteralAttrChar(int c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || "!#$&-.^_`|~".indexOf(c) >= 0;
    }
}
