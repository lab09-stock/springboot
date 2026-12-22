package lab09.stackflow.auth.service;

import org.springframework.transaction.annotation.Transactional;
import lab09.stackflow.auth.entities.RefreshTokenEntity;
import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lab09.stackflow.exceptions.custom.InvalidRefreshTokenException;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.services.RefreshTokenRevoker;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenService implements RefreshTokenRevoker {

    private static final SecureRandom RNG = new SecureRandom();

    private final RefreshTokenRepository repository;

    @Value("${security.jwt.refresh-expiration}")
    private long refreshExpirationSeconds;

    public record Issued(String rawToken, UserEntity user) {}

    /** Chamado no login. */
    @Transactional
    public String create(UserEntity user) {
        String raw = generateRaw();
        repository.save(RefreshTokenEntity.builder()
                .tokenHash(hash(raw))
                .user(user)
                .expiresAt(Instant.now().plusSeconds(refreshExpirationSeconds))
                .revoked(false)
                .build());
        return raw;
    }

    /** Valida o token atual, revoga e emite um novo. */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Issued rotate(String rawToken) {
        RefreshTokenEntity current = repository
                .findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(() -> new InvalidRefreshTokenException("Token inválido"));

        UserEntity user = current.getUser();

        if (current.isRevoked()) {
            // reuso de token já rotacionado: derruba todas as sessões
            repository.revokeAllByUserId(user.getId(), Instant.now());
            throw new InvalidRefreshTokenException("Token reutilizado");
        }
        if (current.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidRefreshTokenException("Token expirado");
        }

        current.setRevoked(true);               // rotação
        String newRaw = create(user);
        return new Issued(newRaw, user);
    }

    @Transactional
    public void revoke(String rawToken) {
        repository.findByTokenHashForUpdate(hash(rawToken))
                .ifPresent(t -> t.setRevoked(true));
    }

    @Override
    @Transactional
    public void revokeAllByUserId(UUID userId) {
        repository.revokeAllByUserId(userId, Instant.now());
    }

    private static String generateRaw() {
        byte[] bytes = new byte[32];            // 256 bits
        RNG.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}