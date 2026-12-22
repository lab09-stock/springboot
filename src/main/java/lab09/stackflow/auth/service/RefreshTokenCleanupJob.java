package lab09.stackflow.auth.service;

import jakarta.transaction.Transactional;
import lab09.stackflow.auth.repositories.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupJob {

    private final RefreshTokenRepository repository;

    // Executa diariamente às 03:00
    @Scheduled(
            cron = "${app.refresh-cleanup.cron:0 0 3 * * *}",
            zone = "America/Sao_Paulo"
    )
    @Transactional
    public void purgeExpired() {
        int deleted = repository.deleteExpired(Instant.now());

        log.info(
                "Limpeza de refresh tokens: {} expirado(s) removido(s)",
                deleted
        );
    }

    // Executa uma vez quando a aplicação estiver pronta
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void cleanupOnStartup() {
        log.info("Executando limpeza de refresh tokens na inicialização...");

        int deleted = repository.deleteExpired(Instant.now());

        log.info(
                "Limpeza inicial de refresh tokens: {} expirado(s) removido(s)",
                deleted
        );
    }
}