package lab09.stackflow.auth;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import lab09.stackflow.auth.entities.RefreshTokenEntity;
import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes de integração do fluxo de Refresh Token.
 * <p>
 * Não usa @Transactional de propósito: a rotação e o lock pessimista dependem de
 * commits reais. A limpeza é feita manualmente no @AfterEach.
 * <p>
 * Requer o Postgres de teste (lab09_test) e as variáveis do .env (chaves JWT, DB_*).
 */

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RefreshTokenFlowTest {

    private static final String COOKIE = "refresh_token";
    private static final String PASSWORD = "Senha@123";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtDecoder jwtDecoder;

    @Value("${security.jwt.refresh-expiration}")
    long refreshExpirationSeconds;

    private UserEntity user;
    private String email;

    @BeforeEach
    void setUp() {
        email = "refresh-" + java.util.UUID.randomUUID() + "@teste.com";
        String cpf = String.format("%011d", ThreadLocalRandom.current().nextLong(100_000_000_00L));
        user = userRepository.save(new UserEntity(
                "Teste", email, cpf, "83999999999", passwordEncoder.encode(PASSWORD)
        ));
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.delete(user);
    }

    // login
    @Test
    @DisplayName("login: access token no corpo e refresh token só no cookie HttpOnly")
    void login_returnsAccessTokenAndHttpOnlyCookie() throws Exception {
        MvcResult result = loginRequest().andExpect(status().isOk()).andReturn();

        String body = result.getResponse().getContentAsString();
        String raw = cookieValue(result);

        assertThat((String) JsonPath.read(body, "$.accessToken")).isNotBlank();
        assertThat((String) JsonPath.read(body, "$.tokenType")).isEqualTo("Bearer");
        assertThat(body).doesNotContain(raw);                    // refresh nunca vai no JSON

        Cookie cookie = result.getResponse().getCookie(COOKIE);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/auth");
        assertThat(cookie.getMaxAge()).isEqualTo((int) refreshExpirationSeconds);
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("SameSite=Strict");
    }

    @Test
    @DisplayName("login: no banco fica só o hash SHA-256, nunca o token original")
    void login_persistsOnlyTheHash() throws Exception {
        String raw = cookieValue(loginRequest().andExpect(status().isOk()).andReturn());

        List<RefreshTokenEntity> tokens = refreshTokenRepository.findAll();

        assertThat(tokens).hasSize(1);
        RefreshTokenEntity saved = tokens.get(0);
        assertThat(saved.getTokenHash()).isNotEqualTo(raw);
        assertThat(saved.getTokenHash()).hasSize(64).isEqualTo(sha256Hex(raw));
        assertThat(saved.isRevoked()).isFalse();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    @DisplayName("access token continua assinado com RS256 e funciona em rota protegida")
    void accessToken_isSignedWithRs256_andAuthorizesProtectedRoute() throws Exception {
        Session session = login();

        Jwt jwt = jwtDecoder.decode(session.accessToken());
        assertThat(jwt.getHeaders().get("alg")).isEqualTo("RS256");
        assertThat(jwt.getSubject()).isEqualTo(email);

        mockMvc.perform(get("/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()))
                .andExpect(status().isOk());
    }

    // refresh

    @Test
    @DisplayName("refresh: emite novo par de tokens e revoga o anterior (rotação)")
    void refresh_rotatesToken() throws Exception {
        Session first = login();

        MvcResult result = refreshRequest(first.refreshToken())
                .andExpect(status().isOk())
                .andReturn();

        String newRaw = cookieValue(result);
        String newAccess = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        assertThat(newRaw).isNotEqualTo(first.refreshToken());
        assertThat(jwtDecoder.decode(newAccess).getSubject()).isEqualTo(email);

        List<RefreshTokenEntity> tokens = refreshTokenRepository.findAll();
        assertThat(tokens).hasSize(2);
        assertThat(find(tokens, first.refreshToken()).isRevoked()).isTrue();
        assertThat(find(tokens, newRaw).isRevoked()).isFalse();
    }

    @Test
    @DisplayName("refresh: o novo token também pode ser rotacionado (cadeia de rotações)")
    void refresh_canBeChained() throws Exception {
        Session first = login();

        String second = cookieValue(refreshRequest(first.refreshToken())
                .andExpect(status().isOk()).andReturn());
        String third = cookieValue(refreshRequest(second)
                .andExpect(status().isOk()).andReturn());

        assertThat(List.of(first.refreshToken(), second, third)).doesNotHaveDuplicates();
        assertThat(refreshTokenRepository.findAll().stream().filter(t -> !t.isRevoked())).hasSize(1);
    }

    @Test
    @DisplayName("refresh: reuso de token já rotacionado devolve 401 e revoga TODAS as sessões")
    void refresh_reuseRevokesAllTokens() throws Exception {
        Session first = login();
        String rotated = cookieValue(refreshRequest(first.refreshToken())
                .andExpect(status().isOk()).andReturn());

        // reapresenta o token antigo (já revogado)
        MvcResult reuse = refreshRequest(first.refreshToken())
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(reuse.getResponse().getCookie(COOKIE).getMaxAge()).isZero();   // cookie limpo
        assertThat(refreshTokenRepository.findAll()).allMatch(RefreshTokenEntity::isRevoked);

        // o token novo, que era válido, também deixou de funcionar
        refreshRequest(rotated).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("refresh: token expirado devolve 401")
    void refresh_expiredTokenIsRejected() throws Exception {
        Session session = login();

        List<RefreshTokenEntity> tokens = refreshTokenRepository.findAll();
        tokens.forEach(t -> t.setExpiresAt(Instant.now().minusSeconds(60)));
        refreshTokenRepository.saveAll(tokens);

        MvcResult result = refreshRequest(session.refreshToken())
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getCookie(COOKIE).getMaxAge()).isZero();
    }

    @Test
    @DisplayName("refresh: sem cookie devolve 401")
    void refresh_withoutCookie_returns401() throws Exception {
        mockMvc.perform(post("/auth/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("refresh: cookie inválido devolve 401 e limpa o cookie")
    void refresh_unknownToken_returns401AndClearsCookie() throws Exception {
        MvcResult result = refreshRequest("token-que-nao-existe")
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getCookie(COOKIE).getMaxAge()).isZero();
    }

    @Test
    @DisplayName("refresh: duas requisições simultâneas com o mesmo token, só uma passa")
    void refresh_concurrentRequests_onlyOneSucceeds() throws Exception {
        Session session = login();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        Callable<Integer> call = () -> {
            ready.countDown();
            go.await();
            return refreshRequest(session.refreshToken()).andReturn().getResponse().getStatus();
        };

        try {
            Future<Integer> a = pool.submit(call);
            Future<Integer> b = pool.submit(call);
            ready.await();
            go.countDown();

            List<Integer> statuses = List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));

            assertThat(statuses).containsExactlyInAnyOrder(200, 401);
        } finally {
            pool.shutdownNow();
        }

        // a requisição perdedora foi tratada como reuso: nenhuma sessão sobra ativa
        assertThat(refreshTokenRepository.findAll()).allMatch(RefreshTokenEntity::isRevoked);
    }

    // logout

    @Test
    @DisplayName("logout: devolve 204, limpa o cookie e invalida o refresh token")
    void logout_revokesToken() throws Exception {
        Session session = login();

        MvcResult result = mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie(COOKIE, session.refreshToken())))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(result.getResponse().getCookie(COOKIE).getMaxAge()).isZero();

        refreshRequest(session.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("logout: sem cookie continua devolvendo 204")
    void logout_withoutCookie_returns204() throws Exception {
        mockMvc.perform(post("/auth/logout")).andExpect(status().isNoContent());
    }

    // helpers

    private record Session(String accessToken, String refreshToken) {}

    private org.springframework.test.web.servlet.ResultActions loginRequest() throws Exception {
        return mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
    }

    private Session login() throws Exception {
        MvcResult result = loginRequest().andExpect(status().isOk()).andReturn();
        String access = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        return new Session(access, cookieValue(result));
    }

    private org.springframework.test.web.servlet.ResultActions refreshRequest(String raw) throws Exception {
        return mockMvc.perform(post("/auth/refresh").cookie(new Cookie(COOKIE, raw)));
    }

    private static String cookieValue(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(COOKIE);
        assertThat(cookie).as("cookie %s presente na resposta", COOKIE).isNotNull();
        return cookie.getValue();
    }

    private static RefreshTokenEntity find(List<RefreshTokenEntity> tokens, String raw) {
        String hash = sha256Hex(raw);
        return tokens.stream()
                .filter(t -> t.getTokenHash().equals(hash))
                .findFirst()
                .orElseThrow(() -> new AssertionError("token não encontrado no banco"));
    }

    private static String sha256Hex(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}