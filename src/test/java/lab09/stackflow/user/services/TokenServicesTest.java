package lab09.stackflow.user.services;

import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lab09.stackflow.auth.service.JwtService;
import lab09.stackflow.auth.service.RefreshTokenService;
import lab09.stackflow.user.entities.UserEntity;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class TokenServicesTest {

    @Test
    void jwtLevaUidEMantemEmailNoSubject() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        when(encoder.encode(any())).thenReturn(
                Jwt.withTokenValue("t").header("alg", "RS256").subject("x").build());
        UserEntity user = new UserEntity("Ana", "ana@x.com", "12345678901", "83999999999", "hash");
        user.setId(UUID.randomUUID());

        new JwtService(encoder, 900).generateToken(user);

        var captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(encoder).encode(captor.capture());
        var claims = captor.getValue().getClaims();
        assertEquals("ana@x.com", claims.getSubject());
        assertEquals(user.getId().toString(), claims.<String>getClaim("uid"));
    }

    @Test
    void revogaTodosOsTokensDoUsuario() {
        RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
        UUID id = UUID.randomUUID();

        new RefreshTokenService(repository).revokeAllByUserId(id);

        verify(repository).revokeAllByUserId(eq(id), any(Instant.class));
    }
}