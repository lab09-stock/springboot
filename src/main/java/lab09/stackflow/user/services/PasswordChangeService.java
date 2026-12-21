package lab09.stackflow.user.services;

import lab09.stackflow.exceptions.custom.InvalidVerificationCodeException;
import lab09.stackflow.exceptions.custom.SamePasswordException;
import lab09.stackflow.exceptions.custom.UserNotFoundException;
import lab09.stackflow.user.dto.ConfirmPasswordChangeRequest;
import lab09.stackflow.user.dto.RequestPasswordChangeRequest;
import lab09.stackflow.user.entities.PasswordChangeCodeEntity;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.PasswordChangeCodeRepository;
import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PasswordChangeService {

    private static final SecureRandom RNG = new SecureRandom();
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final PasswordChangeCodeRepository codeRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRevoker refreshTokenRevoker;
    private final MailService mailService;

    /** Valida as senhas, gera o código e envia por e-mail. */
    @Transactional
    public void requestCode(UUID userId, RequestPasswordChangeRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new SamePasswordException();
        }

        Instant now = Instant.now();
        PasswordChangeCodeEntity pending = codeRepository.findByUserIdForUpdate(userId)
                .orElseGet(() -> {
                    PasswordChangeCodeEntity c = new PasswordChangeCodeEntity();
                    c.setUserId(userId);
                    return c;
                });

        if (pending.getLastSentAt() != null
                && pending.getLastSentAt().plus(RESEND_COOLDOWN).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Aguarde um minuto para pedir um novo código.");
        }

        String code = "%06d".formatted(RNG.nextInt(1_000_000));

        pending.setCodeHash(passwordEncoder.encode(code));
        pending.setNewPasswordHash(passwordEncoder.encode(request.newPassword()));
        pending.setExpiresAt(now.plus(CODE_TTL));
        pending.setLastSentAt(now);
        pending.setAttempts(0);
        codeRepository.save(pending);

        // se o envio falhar, a exceção desfaz a transação e nada fica pendente
        mailService.sendPasswordChangeCode(user.getEmail(), user.getName(), code, CODE_TTL.toMinutes());
    }

    /**
     * Confere o código e aplica a nova senha.
     * noRollbackFor: sem isso o rollback desfaria o incremento de tentativas
     * e o limite de 5 chutes nunca valeria.
     */
    @Transactional(noRollbackFor = InvalidVerificationCodeException.class)
    public void confirm(UUID userId, ConfirmPasswordChangeRequest request) {
        PasswordChangeCodeEntity pending = codeRepository.findByUserIdForUpdate(userId)
                .orElseThrow(InvalidVerificationCodeException::new);

        if (pending.getExpiresAt().isBefore(Instant.now()) || pending.getAttempts() >= MAX_ATTEMPTS) {
            codeRepository.delete(pending);
            throw new InvalidVerificationCodeException();
        }

        if (!passwordEncoder.matches(request.code(), pending.getCodeHash())) {
            pending.setAttempts(pending.getAttempts() + 1);
            codeRepository.save(pending);
            throw new InvalidVerificationCodeException();
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        user.setPassword(pending.getNewPasswordHash()); // já está com hash
        userRepository.saveAndFlush(user);

        // flush explícito: o revokeAll usa clearAutomatically e descartaria o delete pendente
        codeRepository.delete(pending);
        codeRepository.flush();

        refreshTokenRevoker.revokeAllByUserId(userId);
    }
}