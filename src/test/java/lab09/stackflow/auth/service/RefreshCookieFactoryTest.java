package lab09.stackflow.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

import static org.junit.jupiter.api.Assertions.*;

/** Teste unitário puro (sem Spring, sem banco). */
class RefreshCookieFactoryTest {

    @Test
    void createUsesConfiguredAttributes() {
        ResponseCookie c = new RefreshCookieFactory(true, "None", 604800).create("abc");
        assertEquals("refresh_token", c.getName());
        assertEquals("abc", c.getValue());
        assertTrue(c.isHttpOnly());
        assertTrue(c.isSecure());
        assertEquals("None", c.getSameSite());
        assertEquals("/auth", c.getPath());
        assertEquals(604800, c.getMaxAge().getSeconds());
    }

    @Test
    void clearKeepsSameAttributesWithMaxAgeZero() {
        ResponseCookie c = new RefreshCookieFactory(false, "Strict", 604800).clear();
        assertEquals("", c.getValue());
        assertEquals(0, c.getMaxAge().getSeconds());
        assertTrue(c.isHttpOnly());
        assertFalse(c.isSecure());
        assertEquals("Strict", c.getSameSite());
        assertEquals("/auth", c.getPath());
    }

    @Test
    void sameSiteNoneWithoutSecureFailsFast() {
        assertThrows(IllegalStateException.class, () -> new RefreshCookieFactory(false, "None", 60));
    }

    @Test
    void invalidSameSiteFailsFast() {
        assertThrows(IllegalStateException.class, () -> new RefreshCookieFactory(true, "Foo", 60));
    }
}