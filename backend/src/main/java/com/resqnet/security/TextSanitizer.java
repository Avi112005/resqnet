package com.resqnet.security;

import java.text.Normalizer;

/**
 * Normalises free text before it is stored.
 *
 * <p>Text is stored as plain text and never as HTML; the frontend (React) escapes everything it renders, which is
 * the real protection against XSS. This class adds defence in depth: it removes control characters, invisible
 * "format" characters (zero-width characters and right-to-left overrides, which can disguise text, e.g.
 * "Trojan Source" tricks), and normalises Unicode so that look-alike strings compare equal.</p>
 */
public final class TextSanitizer {
    private TextSanitizer() {
    }

    /** A single-line value (names, areas, reasons): one line, whitespace collapsed, trimmed. */
    public static String line(String s) {
        if (s == null) return null;
        return strip(s, false).replaceAll("\\s+", " ").trim();
    }

    /** A multi-line value (notes): line breaks kept, at most one blank line in a row, trimmed. */
    public static String multiline(String s) {
        if (s == null) return null;
        return strip(s.replace("\r\n", "\n").replace('\r', '\n'), true)
                .replaceAll("[ \\t]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String strip(String s, boolean keepNewlines) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder(n.length());
        n.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            boolean control = type == Character.CONTROL && !(keepNewlines && cp == '\n') && cp != '\t';
            boolean invisible = type == Character.FORMAT || type == Character.PRIVATE_USE
                    || type == Character.SURROGATE || type == Character.UNASSIGNED;
            if (!control && !invisible) out.appendCodePoint(cp);
        });
        return out.toString();
    }
}
