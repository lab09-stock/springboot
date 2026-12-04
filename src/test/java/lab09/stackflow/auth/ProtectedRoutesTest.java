package lab09.stackflow.auth;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProtectedRoutesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    private String sign(JwtEncoder encoder, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("StackFlow")
                .subject("ana@stackflow.com")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("name", "Ana")
                .claim("role", "ADMIN")
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private String validToken() {
        Instant now = Instant.now();
        return sign(jwtEncoder, now, now.plus(1, ChronoUnit.HOURS));
    }

    private JwtEncoder encoderWithAnotherKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                .privateKey(pair.getPrivate())
                .keyID("outra-chave")
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    // rotas privadas
    @Test
    void me_semToken_retorna401() throws Exception {
        mockMvc.perform(get("/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication error"));
    }

    @Test
    void me_tokenMalformado_retorna401InvalidToken() throws Exception {
        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer isso.nao.eh.um.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid token"));
    }

    @Test
    void me_tokenAssinadoComOutraChave_retorna401InvalidToken() throws Exception {
        Instant now = Instant.now();
        String forged = sign(encoderWithAnotherKey(), now, now.plus(1, ChronoUnit.HOURS));

        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid token"));
    }

    @Test
    void me_tokenExpirado_retorna401TokenExpired() throws Exception {
        Instant now = Instant.now();
        // expirou há 1 hora
        String expired = sign(jwtEncoder, now.minus(2, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));

        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Token expired"));
    }

    @Test
    void me_tokenValido_retorna200ComDadosDoUsuario() throws Exception {
        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ana@stackflow.com"))
                .andExpect(jsonPath("$.name").value("Ana"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void rotaInexistenteComTokenValido_naoEhPublica() throws Exception {
        // anyRequest().authenticated(): sem token nunca chega a ser 404
        mockMvc.perform(get("/qualquer-rota"))
                .andExpect(status().isUnauthorized());
    }

    // rotas públicas
    @Test
    void login_ehPublico_corpoInvalidoRetorna400eNao401() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publicKeyPem_ehPublico() throws Exception {
        mockMvc.perform(get("/auth/public-key"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("BEGIN PUBLIC KEY")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("PRIVATE"))));
    }
}