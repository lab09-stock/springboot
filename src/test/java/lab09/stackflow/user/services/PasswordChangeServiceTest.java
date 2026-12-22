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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordChangeServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final String NEW_PASSWORD = "novaSenha123";

    @Mock UserRepository userRepository;
    @Mock PasswordChangeCodeRepository codeRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock RefreshTokenRevoker refreshTokenRevoker;
    @Mock MailService mailService;
    @Mock UserEntity user;

    @InjectMocks PasswordChangeService service;

    private static RequestPasswordChangeRequest request(String password) {
        return new RequestPasswordChangeRequest(password, password);
    }

    private static PasswordChangeCodeEntity pending(Instant expiresAt, int attempts) {
        PasswordChangeCodeEntity p = new PasswordChangeCodeEntity();
        p.setUserId(USER_ID);
        p.setCodeHash("code-hash");
        p.setNewPasswordHash("new-password-hash");
        p.setExpiresAt(expiresAt);
        p.setLastSentAt(Instant.now().minusSeconds(120));
        p.setAttempts(attempts);
        return p;
    }

    @Nested
    @DisplayName("Etapa 1: pedir o código")
    class RequestCode {

        @Test
        @DisplayName("gera código de 6 dígitos, guarda só hashes e envia o código por e-mail")
        void sendsCodeByEmailAndStoresOnlyHashes() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
            when(user.getPassword()).thenReturn("current-hash");
            when(user.getEmail()).thenReturn("joao@test.com");
            when(user.getName()).thenReturn("João");
            when(passwordEncoder.matches(NEW_PASSWORD, "current-hash")).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash:" + i.getArgument(0));
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());

            Instant before = Instant.now();
            service.requestCode(USER_ID, request(NEW_PASSWORD));
            Instant after = Instant.now();

            ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
            verify(mailService).sendPasswordChangeCode(
                    eq("joao@test.com"), eq("João"), code.capture(), eq(10L));
            assertThat(code.getValue()).matches("\\d{6}");

            ArgumentCaptor<PasswordChangeCodeEntity> saved =
                    ArgumentCaptor.forClass(PasswordChangeCodeEntity.class);
            verify(codeRepository).save(saved.capture());
            PasswordChangeCodeEntity entity = saved.getValue();

            assertThat(entity.getUserId()).isEqualTo(USER_ID);
            assertThat(entity.getAttempts()).isZero();
            assertThat(entity.getExpiresAt())
                    .isBetween(before.plus(Duration.ofMinutes(10)), after.plus(Duration.ofMinutes(10)));

            // nada em texto puro
            assertThat(entity.getCodeHash()).isEqualTo("hash:" + code.getValue());
            assertThat(entity.getCodeHash()).isNotEqualTo(code.getValue());
            assertThat(entity.getNewPasswordHash()).isEqualTo("hash:" + NEW_PASSWORD);
            assertThat(entity.getNewPasswordHash()).isNotEqualTo(NEW_PASSWORD);
        }

        @Test
        @DisplayName("rejeita nova senha igual à atual e não envia e-mail nem grava nada")
        void rejectsSameAsCurrentPassword() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
            when(user.getPassword()).thenReturn("current-hash");
            when(passwordEncoder.matches(NEW_PASSWORD, "current-hash")).thenReturn(true);

            assertThrows(SamePasswordException.class,
                    () -> service.requestCode(USER_ID, request(NEW_PASSWORD)));

            verifyNoInteractions(mailService, codeRepository);
        }

        @Test
        @DisplayName("usuário inexistente lança UserNotFoundException")
        void userNotFound() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class,
                    () -> service.requestCode(USER_ID, request(NEW_PASSWORD)));

            verifyNoInteractions(mailService, codeRepository);
        }

        @Test
        @DisplayName("novo pedido antes de 60s retorna 429 e não reenvia e-mail")
        void cooldownBlocksResend() {
            PasswordChangeCodeEntity existing = pending(Instant.now().plus(Duration.ofMinutes(9)), 0);
            existing.setLastSentAt(Instant.now().minusSeconds(10));

            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(existing));

            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.requestCode(USER_ID, request(NEW_PASSWORD)));

            assertThat(ex.getStatusCode().value()).isEqualTo(429);
            verifyNoInteractions(mailService);
            verify(codeRepository, never()).save(any());
        }

        @Test
        @DisplayName("após o intervalo de 60s, substitui o pedido anterior e zera as tentativas")
        void resendAfterCooldownReplacesPreviousRequest() {
            PasswordChangeCodeEntity existing = pending(Instant.now().plusSeconds(30), 3);
            existing.setLastSentAt(Instant.now().minusSeconds(61));

            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
            when(user.getEmail()).thenReturn("joao@test.com");
            when(user.getName()).thenReturn("João");
            when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash:" + i.getArgument(0));
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(existing));

            service.requestCode(USER_ID, request(NEW_PASSWORD));

            verify(codeRepository).save(existing);
            assertThat(existing.getAttempts()).isZero();
            assertThat(existing.getCodeHash()).isNotEqualTo("code-hash");
            assertThat(existing.getNewPasswordHash()).isEqualTo("hash:" + NEW_PASSWORD);
            assertThat(existing.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofMinutes(9)));
            verify(mailService).sendPasswordChangeCode(
                    eq("joao@test.com"), eq("João"), anyString(), anyLong());
        }

        @Test
        @DisplayName("falha no envio do e-mail é propagada (a transação faz rollback do pedido)")
        void mailFailurePropagates() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
            when(user.getEmail()).thenReturn("joao@test.com");
            when(user.getName()).thenReturn("João");
            when(passwordEncoder.encode(anyString())).thenReturn("hash");
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());
            org.mockito.Mockito.doThrow(new ResponseStatusException(
                            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE))
                    .when(mailService).sendPasswordChangeCode(anyString(), anyString(), anyString(), anyLong());

            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.requestCode(USER_ID, request(NEW_PASSWORD)));

            assertThat(ex.getStatusCode().value()).isEqualTo(503);
        }
    }

    @Nested
    @DisplayName("Etapa 2: confirmar o código")
    class Confirm {

        @Test
        @DisplayName("código correto aplica a senha, apaga o pedido e revoga os refresh tokens, nessa ordem")
        void correctCodeChangesPassword() {
            PasswordChangeCodeEntity p = pending(Instant.now().plus(Duration.ofMinutes(5)), 0);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));
            when(passwordEncoder.matches("123456", "code-hash")).thenReturn(true);
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

            service.confirm(USER_ID, new ConfirmPasswordChangeRequest("123456"));

            verify(user).setPassword("new-password-hash"); // já vem com hash, não é re-encodada
            verify(passwordEncoder, never()).encode(anyString());

            InOrder order = inOrder(userRepository, codeRepository, refreshTokenRevoker);
            order.verify(userRepository).saveAndFlush(user);
            order.verify(codeRepository).delete(p);
            order.verify(codeRepository).flush();
            order.verify(refreshTokenRevoker).revokeAllByUserId(USER_ID);
        }

        @Test
        @DisplayName("sem pedido pendente lança InvalidVerificationCodeException")
        void noPendingRequest() {
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());

            assertThrows(InvalidVerificationCodeException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("123456")));

            verifyNoInteractions(refreshTokenRevoker);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("código errado incrementa as tentativas e não altera a senha")
        void wrongCodeIncrementsAttempts() {
            PasswordChangeCodeEntity p = pending(Instant.now().plus(Duration.ofMinutes(5)), 1);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));
            when(passwordEncoder.matches("000000", "code-hash")).thenReturn(false);

            assertThrows(InvalidVerificationCodeException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("000000")));

            assertThat(p.getAttempts()).isEqualTo(2);
            verify(codeRepository).save(p);
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(refreshTokenRevoker);
        }

        @Test
        @DisplayName("código expirado é apagado e rejeitado sem nem comparar o código")
        void expiredCode() {
            PasswordChangeCodeEntity p = pending(Instant.now().minusSeconds(1), 0);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));

            assertThrows(InvalidVerificationCodeException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("123456")));

            verify(codeRepository).delete(p);
            verify(passwordEncoder, never()).matches(anyString(), anyString());
            verifyNoInteractions(refreshTokenRevoker);
        }

        @Test
        @DisplayName("após 5 tentativas erradas, até o código correto é rejeitado e o pedido é apagado")
        void tooManyAttemptsRejectsEvenCorrectCode() {
            PasswordChangeCodeEntity p = pending(Instant.now().plus(Duration.ofMinutes(5)), 5);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));

            assertThrows(InvalidVerificationCodeException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("123456")));

            verify(codeRepository).delete(p);
            verify(passwordEncoder, never()).matches(anyString(), anyString());
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(refreshTokenRevoker);
        }

        @Test
        @DisplayName("a 5ª tentativa errada é contada (4 -> 5)")
        void fifthWrongAttemptIsCounted() {
            PasswordChangeCodeEntity p = pending(Instant.now().plus(Duration.ofMinutes(5)), 4);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));
            when(passwordEncoder.matches("000000", "code-hash")).thenReturn(false);

            assertThrows(InvalidVerificationCodeException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("000000")));

            assertThat(p.getAttempts()).isEqualTo(5);
        }

        @Test
        @DisplayName("usuário removido entre as etapas: não revoga tokens")
        void userDeletedBetweenSteps() {
            PasswordChangeCodeEntity p = pending(Instant.now().plus(Duration.ofMinutes(5)), 0);
            when(codeRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(p));
            when(passwordEncoder.matches("123456", "code-hash")).thenReturn(true);
            when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class,
                    () -> service.confirm(USER_ID, new ConfirmPasswordChangeRequest("123456")));

            verifyNoInteractions(refreshTokenRevoker);
        }
    }
}