package lab09.stackflow.user.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordChangeRequestsValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static Set<String> messages(Object dto) {
        return validator.validate(dto).stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    @Nested
    class RequestPasswordChange {

        @Test
        void validRequest() {
            assertThat(messages(new RequestPasswordChangeRequest("novaSenha123", "novaSenha123"))).isEmpty();
        }

        @Test
        void confirmationMustMatch() {
            assertThat(messages(new RequestPasswordChangeRequest("novaSenha123", "outraSenha123")))
                    .contains("A confirmação não é igual à nova senha");
        }

        @Test
        void confirmationIsCaseSensitive() {
            assertThat(messages(new RequestPasswordChangeRequest("novaSenha123", "NOVASENHA123")))
                    .contains("A confirmação não é igual à nova senha");
        }

        @Test
        void missingConfirmationIsRejected() {
            assertThat(messages(new RequestPasswordChangeRequest("novaSenha123", null)))
                    .contains("A confirmação da nova senha é obrigatória");
        }

        @Test
        void blankPasswordIsRejected() {
            assertThat(messages(new RequestPasswordChangeRequest("", "")))
                    .contains("A nova senha é obrigatória");
        }

        @Test
        void shorterThan8CharsIsRejected() {
            assertThat(messages(new RequestPasswordChangeRequest("abc1234", "abc1234")))
                    .contains("A nova senha deve ter pelo menos 8 caracteres");
        }

        @Test
        void exactly8CharsIsAccepted() {
            assertThat(messages(new RequestPasswordChangeRequest("abcd1234", "abcd1234"))).isEmpty();
        }

        @Test
        void exactly72BytesIsAccepted() {
            String pwd = "a".repeat(72);
            assertThat(messages(new RequestPasswordChangeRequest(pwd, pwd))).isEmpty();
        }

        @Test
        void moreThan72BytesIsRejected() {
            String pwd = "a".repeat(73);
            assertThat(messages(new RequestPasswordChangeRequest(pwd, pwd)))
                    .contains("A nova senha deve ter no máximo 72 bytes");
        }

        @Test
        void limitIsInBytesNotCharacters() {
            // "é" ocupa 2 bytes em UTF-8: 36 caracteres = 72 bytes (ok), 37 = 74 bytes (rejeita)
            String ok = "\u00e9".repeat(36);
            String tooLong = "\u00e9".repeat(37);

            assertThat(messages(new RequestPasswordChangeRequest(ok, ok))).isEmpty();
            assertThat(messages(new RequestPasswordChangeRequest(tooLong, tooLong)))
                    .contains("A nova senha deve ter no máximo 72 bytes");
        }
    }

    @Nested
    class ConfirmPasswordChange {

        @Test
        void sixDigitCodeIsAccepted() {
            assertThat(messages(new ConfirmPasswordChangeRequest("123456"))).isEmpty();
        }

        @Test
        void leadingZerosAreAccepted() {
            assertThat(messages(new ConfirmPasswordChangeRequest("000123"))).isEmpty();
        }

        @Test
        void surroundingSpacesAreTrimmed() {
            ConfirmPasswordChangeRequest request = new ConfirmPasswordChangeRequest("  123456 ");
            assertThat(request.code()).isEqualTo("123456");
            assertThat(messages(request)).isEmpty();
        }

        @Test
        void wrongLengthIsRejected() {
            assertThat(messages(new ConfirmPasswordChangeRequest("12345")))
                    .contains("O código deve ter 6 dígitos");
            assertThat(messages(new ConfirmPasswordChangeRequest("1234567")))
                    .contains("O código deve ter 6 dígitos");
        }

        @Test
        void nonDigitsAreRejected() {
            assertThat(messages(new ConfirmPasswordChangeRequest("12a456")))
                    .contains("O código deve ter 6 dígitos");
        }

        @Test
        void blankOrNullIsRejected() {
            assertThat(messages(new ConfirmPasswordChangeRequest(""))).contains("O código é obrigatório");
            assertThat(messages(new ConfirmPasswordChangeRequest(null))).contains("O código é obrigatório");
        }
    }
}