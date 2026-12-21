package lab09.stackflow.auth.service;

import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Remove refresh tokens já expirados. Revogados ainda dentro da validade são
 * preservados de propósito: é por eles que rotate() detecta reuso.
 */

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupJob {

    private final RefreshTokenRepository repository;

    @Scheduled(cron = "${app.refresh-cleanup.cron:0 0 3 * * *}")
    @Transactional
    public void purgeExpired() {
        int deleted = repository.deleteExpired(Instant.now());
        log.info("Limpeza de refresh tokens: {} expirado(s) removido(s)", deleted);
    }
}