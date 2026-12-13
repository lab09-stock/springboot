package lab09.stackflow.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Requer o Postgres de teste (lab09_test) e as chaves JWT do .env, como no profile "test".
 * Se o seu UserRequest tiver validações diferentes (telefone, senha), ajuste registerBody().
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthSessionIntegrationTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:3000";   // application-test.properties
    private static final String EVIL_ORIGIN = "https://evil.example";
    private static final String COOKIE = "refresh_token";
    private static final Pattern VALUE = Pattern.compile(COOKIE + "=([^;]*)");
    private static final String PASSWORD = "Senha@12345";

    @Autowired MockMvc mvc;

    private String email;

    @BeforeEach
    void registerUser() throws Exception {
        email = "it-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(registerBody()))
                .andExpect(status().is2xxSuccessful());
    }

    // cookie no login

    @Test
    void loginSetsHttpOnlyCookieWithExpectedAttributes() throws Exception {
        String setCookie = refreshSetCookie(login());
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Path=/auth"));
        assertTrue(setCookie.contains("SameSite=Strict"));
        assertFalse(setCookie.contains("Secure"), "profile test usa secure=false");
        assertFalse(valueOf(setCookie).isBlank());
    }

    // logout

    @Test
    void logoutReturns204ClearsCookieAndRevokesToken() throws Exception {
        String token = valueOf(refreshSetCookie(login()));

        MvcResult out = mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, token)))
                .andExpect(status().isNoContent()).andReturn();

        String cleared = refreshSetCookie(out);
        assertTrue(cleared.contains("Max-Age=0"));
        assertEquals("", valueOf(cleared));

        // token revogado não renova mais
        mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutIsIdempotent() throws Exception {
        mvc.perform(post("/auth/logout")).andExpect(status().isNoContent());
        mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, "token-desconhecido")))
                .andExpect(status().isNoContent());

        String token = valueOf(refreshSetCookie(login()));
        mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, token))).andExpect(status().isNoContent());
        mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, token))).andExpect(status().isNoContent());
    }

    @Test
    void logoutOnlyAffectsCurrentSession() throws Exception {
        String sessionA = valueOf(refreshSetCookie(login()));
        String sessionB = valueOf(refreshSetCookie(login()));

        mvc.perform(post("/auth/logout").cookie(new Cookie(COOKIE, sessionA))).andExpect(status().isNoContent());

        mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, sessionB))).andExpect(status().isOk());
    }

    // refresh

    @Test
    void refreshWithoutCookieReturns401() throws Exception {
        mvc.perform(post("/auth/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRotatesAndReuseRevokesAllSessions() throws Exception {
        String first = valueOf(refreshSetCookie(login()));

        MvcResult r1 = mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, first)))
                .andExpect(status().isOk()).andReturn();
        String second = valueOf(refreshSetCookie(r1));
        assertNotEquals(first, second);

        // reuso do token antigo: 401 + cookie removido
        MvcResult reuse = mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, first)))
                .andExpect(status().isUnauthorized()).andReturn();
        assertTrue(refreshSetCookie(reuse).contains("Max-Age=0"));

        // revogação em massa: o token novo também deixou de valer
        mvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, second)))
                .andExpect(status().isUnauthorized());
    }

    // CSRF (Origin) e CORS

    @Test
    void cookieEndpointsRejectUnknownOrigin() throws Exception {
        String token = valueOf(refreshSetCookie(login()));
        mvc.perform(post("/auth/refresh").header(HttpHeaders.ORIGIN, EVIL_ORIGIN)
                .cookie(new Cookie(COOKIE, token))).andExpect(status().isForbidden());
        mvc.perform(post("/auth/logout").header(HttpHeaders.ORIGIN, EVIL_ORIGIN)
                .cookie(new Cookie(COOKIE, token))).andExpect(status().isForbidden());

        // o token não foi consumido pelas tentativas bloqueadas
        mvc.perform(post("/auth/refresh").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .cookie(new Cookie(COOKIE, token))).andExpect(status().isOk());
    }

    @Test
    void cookieEndpointsAcceptAllowedOrigin() throws Exception {
        mvc.perform(post("/auth/logout").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN))
                .andExpect(status().isNoContent());
    }

    @Test
    void corsPreflightAllowsCredentialsOnlyForConfiguredOrigin() throws Exception {
        MvcResult ok = mvc.perform(options("/auth/logout")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andReturn();
        assertEquals(ALLOWED_ORIGIN, ok.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        assertEquals("true", ok.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));

        MvcResult bad = mvc.perform(options("/auth/logout")
                        .header(HttpHeaders.ORIGIN, EVIL_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andReturn();
        assertNull(bad.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    // helpers

    private MvcResult login() throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn();
    }

    private static String refreshSetCookie(MvcResult r) {
        return r.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(c -> c.startsWith(COOKIE + "=")).findFirst()
                .orElseThrow(() -> new AssertionError("Set-Cookie do refresh_token ausente"));
    }

    private static String valueOf(String setCookie) {
        Matcher m = VALUE.matcher(setCookie);
        assertTrue(m.find());
        return m.group(1);
    }

    private String registerBody() {
        return "{\"name\":\"Teste Integracao\",\"email\":\"" + email + "\",\"cpf\":\"" + randomCpf()
                + "\",\"phone\":\"119" + (10_000_000 + new Random().nextInt(90_000_000))
                + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    //CPF com dígitos verificadores válidos (evita colisão em constraint unique e @CPF)
    private static String randomCpf() {
        Random rnd = new Random();
        int[] d = new int[11];
        for (int i = 0; i < 9; i++) d[i] = rnd.nextInt(10);
        d[9] = checkDigit(d, 9);
        d[10] = checkDigit(d, 10);
        StringBuilder sb = new StringBuilder();
        for (int x : d) sb.append(x);
        return sb.toString();
    }

    private static int checkDigit(int[] d, int len) {
        int sum = 0;
        for (int i = 0; i < len; i++) sum += d[i] * (len + 1 - i);
        int r = (sum * 10) % 11;
        return r == 10 ? 0 : r;
    }
}