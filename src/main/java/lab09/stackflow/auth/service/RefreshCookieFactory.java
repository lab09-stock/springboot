package lab09.stackflow.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class RefreshCookieFactory {

    public static final String NAME = "refresh_token";
    private static final Set<String> SAME_SITE_VALUES = Set.of("Strict", "Lax", "None");

    private final boolean secure;
    private final String sameSite;
    private final long maxAgeSeconds;

    public RefreshCookieFactory(
            @Value("${app.cookie.secure}") boolean secure,
            @Value("${app.cookie.same-site:Strict}") String sameSite,
            @Value("${security.jwt.refresh-expiration}") long maxAgeSeconds
    ) {
        if (!SAME_SITE_VALUES.contains(sameSite)) {
            throw new IllegalStateException("app.cookie.same-site inválido: " + sameSite);
        }
        // Browsers rejeitam SameSite=None sem Secure: falha cedo, na subida da app.
        if ("None".equals(sameSite) && !secure) {
            throw new IllegalStateException("SameSite=None exige app.cookie.secure=true");
        }
        this.secure = secure;
        this.sameSite = sameSite;
        this.maxAgeSeconds = maxAgeSeconds;
    }

    public ResponseCookie create(String raw) {
        return base(raw).maxAge(maxAgeSeconds).build();
    }

    /** Mesmos atributos (path, secure, samesite) do cookie original, senão o browser não remove. */
    public ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path("/auth");
    }
}