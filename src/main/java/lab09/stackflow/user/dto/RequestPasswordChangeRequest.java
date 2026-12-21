package lab09.stackflow.user.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

/** Passo 1: só a nova senha e a confirmação. */
public record RequestPasswordChangeRequest(
        @NotBlank(message = "A nova senha é obrigatória")
        @Size(min = 8, message = "A nova senha deve ter pelo menos 8 caracteres")
        String newPassword,

        @NotBlank(message = "A confirmação da nova senha é obrigatória")
        String confirmNewPassword
) {
    // O BCrypt considera no máximo 72 bytes (não caracteres)
    @AssertTrue(message = "A nova senha deve ter no máximo 72 bytes")
    public boolean isNewPasswordWithinBcryptLimit() {
        return newPassword == null || newPassword.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @AssertTrue(message = "A confirmação não é igual à nova senha")
    public boolean isPasswordsMatching() {
        return newPassword == null || newPassword.equals(confirmNewPassword);
    }
}