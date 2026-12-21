package lab09.stackflow.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Defesa em profundidade contra CSRF nos endpoints que dependem de cookie
 * (/auth/refresh e /auth/logout). SameSite já protege entre sites, mas não
 * entre subdomínios do mesmo site;
 *
 * - Sem Origin (Node server-side, curl): passa. CSRF é ataque de browser, e browsers
 *   sempre enviam Origin em POST cross-origin.
 * - Origin igual à da própria API (ex.: Swagger UI): passa.
 * - Não é @Component de propósito: o Spring Boot registraria o filtro também fora do Security.
 */
public class OriginCheckFilter extends OncePerRequestFilter {

    private static final Set<String> PROTECTED = Set.of("/auth/refresh", "/auth/logout");

    private final List<String> allowedOrigins;

    public OriginCheckFilter(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !PROTECTED.contains(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String origin = request.getHeader("Origin");
        if (origin != null && !allowedOrigins.contains(origin) && !origin.equals(selfOrigin(request))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Origin não permitida");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String selfOrigin(HttpServletRequest r) {
        int port = r.getServerPort();
        boolean defaultPort = ("http".equals(r.getScheme()) && port == 80)
                || ("https".equals(r.getScheme()) && port == 443);
        return r.getScheme() + "://" + r.getServerName() + (defaultPort ? "" : ":" + port);
    }
}