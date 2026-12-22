package lab09.stackflow.auth.service;

import lab09.stackflow.auth.entities.RefreshTokenEntity;
import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lab09.stackflow.exceptions.custom.InvalidRefreshTokenException;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.CronTask;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Valida a limpeza agendada de refresh tokens contra o banco de teste (lab09_test).
 * Não usei @Transactional na classe de propósito: o job tem a própria transação e
 * quero ver o efeito real do DELETE commitado.
 */
@SpringBootTest
@ActiveProfiles("test")
class RefreshTokenCleanupJobTest {

    @Autowired RefreshTokenCleanupJob job;
    @Autowired RefreshTokenService refreshTokenService;
    @Autowired RefreshTokenRepository tokenRepository;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ScheduledAnnotationBeanPostProcessor scheduler;

    private UserEntity user;

    @BeforeEach
    void setUp() {
        tokenRepository.deleteAll();
        String cpf = String.valueOf(ThreadLocalRandom.current().nextLong(10_000_000_000L, 99_999_999_999L));
        user = userRepository.save(new UserEntity(
                "Cleanup Test",
                "cleanup-" + UUID.randomUUID() + "@test.com",
                cpf,
                "83999999999",
                passwordEncoder.encode("senha1234")));
    }

    @AfterEach
    void tearDown() {
        tokenRepository.deleteAll();
        userRepository.deleteById(user.getId());
    }

    @Test
    void shouldDeleteOnlyExpiredTokensAndPreserveValidOnes() {
        Instant past = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant future = Instant.now().plus(1, ChronoUnit.DAYS);

        RefreshTokenEntity expiredActive = save(past, false);
        RefreshTokenEntity expiredRevoked = save(past, true);
        RefreshTokenEntity validActive = save(future, false);
        RefreshTokenEntity validRevoked = save(future, true);

        job.purgeExpired();

        assertThat(tokenRepository.findById(expiredActive.getId())).isEmpty();
        assertThat(tokenRepository.findById(expiredRevoked.getId())).isEmpty();
        assertThat(tokenRepository.findById(validActive.getId())).isPresent();
        assertThat(tokenRepository.findById(validRevoked.getId())).isPresent();
        assertThat(tokenRepository.count()).isEqualTo(2);
    }


    @Test
    void shouldDeleteExpiredTokensOnStartup() {
        RefreshTokenEntity expired = save(
                Instant.now().minus(1, ChronoUnit.HOURS),
                false
        );

        RefreshTokenEntity valid = save(
                Instant.now().plus(1, ChronoUnit.DAYS),
                false
        );

        job.cleanupOnStartup();

        assertThat(tokenRepository.findById(expired.getId())).isEmpty();
        assertThat(tokenRepository.findById(valid.getId())).isPresent();
    }


    @Test
    void shouldNotDeleteAnythingWhenNoTokensAreExpired() {
        save(Instant.now().plus(1, ChronoUnit.DAYS), false);
        save(Instant.now().plus(1, ChronoUnit.DAYS), true);

        job.purgeExpired();

        assertThat(tokenRepository.count()).isEqualTo(2);
    }

    @Test
    void shouldBeIdempotentWhenExecutedTwice() {
        save(Instant.now().minus(1, ChronoUnit.HOURS), false);
        save(Instant.now().plus(1, ChronoUnit.DAYS), false);

        job.purgeExpired();
        job.purgeExpired();

        assertThat(tokenRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldDetectTokenReuseAfterCleanup() {
        String raw = refreshTokenService.create(user);
        refreshTokenService.rotate(raw);          // revoga o token e emite outro

        job.purgeExpired();                        // não pode apagar o revogado ainda válido

        assertThatThrownBy(() -> refreshTokenService.rotate(raw))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .hasMessageContaining("reutilizado");

        // reuso derruba todas as sessões do usuário
        assertThat(tokenRepository.findAll()).isNotEmpty().allMatch(RefreshTokenEntity::isRevoked);
    }

    @Test
    void shouldRejectExpiredTokenBeforeAndAfterCleanup() {
        String raw = "token-expirado-" + UUID.randomUUID();
        tokenRepository.save(RefreshTokenEntity.builder()
                .tokenHash(sha256(raw))
                .user(user)
                .expiresAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .revoked(false)
                .build());

        assertThatThrownBy(() -> refreshTokenService.rotate(raw))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .hasMessageContaining("expirado");

        job.purgeExpired();

        assertThatThrownBy(() -> refreshTokenService.rotate(raw))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .hasMessageContaining("inválido");
    }

    @Test
    void shouldRegisterScheduledJobWithDefaultCron() {
        // Falha se faltar @EnableScheduling ou a anotação @Scheduled
        assertThat(scheduler.getScheduledTasks())
                .map(t -> t.getTask())
                .filteredOn(CronTask.class::isInstance)
                .map(t -> ((CronTask) t).getExpression())
                .contains("0 0 3 * * *");
    }

    private RefreshTokenEntity save(Instant expiresAt, boolean revoked) {
        return tokenRepository.save(RefreshTokenEntity.builder()
                .tokenHash(UUID.randomUUID().toString())
                .user(user)
                .expiresAt(expiresAt)
                .revoked(revoked)
                .build());
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}