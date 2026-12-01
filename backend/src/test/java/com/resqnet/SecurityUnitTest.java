package com.resqnet;

import static org.junit.jupiter.api.Assertions.*;

import com.resqnet.security.StartupSecurityCheck;
import com.resqnet.security.TextSanitizer;
import org.junit.jupiter.api.Test;

/** Unit tests for the input normaliser and the production configuration check. */
class SecurityUnitTest {

    @Test
    void sanitizerRemovesInvisibleAndControlCharacters() {
        assertEquals("Sayajigunj", TextSanitizer.line("  Saya​jigunj\u0000 "));
        assertEquals("admin evil", TextSanitizer.line("admin‮ evil"));        // right-to-left override removed
        assertEquals("a b c", TextSanitizer.line("a\n b\tc"));                     // one line
        assertEquals("line 1\n\nline 2", TextSanitizer.multiline("line 1\r\n\r\n\r\n\r\nline 2")); // newlines kept
        assertEquals("<b>x</b>", TextSanitizer.line("<b>x</b>"));                  // plain text is kept as is
        assertEquals("é", TextSanitizer.line("é"));                          // Unicode normalised (NFC)
        assertNull(TextSanitizer.line(null));
    }

    @Test
    void productionRefusesInsecureConfiguration() {
        var bad = new StartupSecurityCheck(true, "", "admin@123", "", "http://localhost:5173");
        var e = assertThrows(IllegalStateException.class, bad::check);
        assertTrue(e.getMessage().contains("JWT_SECRET"));
        assertTrue(e.getMessage().contains("ADMIN_PASSWORD"));
        assertTrue(e.getMessage().contains("AI_SERVICE_TOKEN"));
        assertTrue(e.getMessage().contains("CORS_ORIGINS"));

        new StartupSecurityCheck(true, "x".repeat(40), "My-own-Passw0rd", "y".repeat(32), "https://resqnet.vercel.app").check();
        new StartupSecurityCheck(false, "", "admin@123", "", "http://localhost:5173").check(); // local development
    }
}
