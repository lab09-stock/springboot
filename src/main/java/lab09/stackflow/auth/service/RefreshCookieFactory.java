package lab09.stackflow.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshCookieFactory {

    public static final String NAME = "refresh_token";

    private final boolean secure;
    private final long maxAgeSeconds;

    public RefreshCookieFactory(
            @Value("${app.cookie.secure}") boolean secure,
            @Value("${security.jwt.refresh-expiration}") long maxAgeSeconds
    ) {
        this.secure = secure;
        this.maxAgeSeconds = maxAgeSeconds;
    }

    public ResponseCookie create(String raw) {
        return base(raw).maxAge(maxAgeSeconds).build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/auth");
    }
}