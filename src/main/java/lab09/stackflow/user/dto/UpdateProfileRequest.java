package lab09.stackflow.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record UpdateProfileRequest(
        @Size(min = 1, max = 100, message = "O nome deve ter entre 1 e 100 caracteres")
        String name,

        @Size(min = 1, max = 254, message = "O e-mail deve ter entre 1 e 254 caracteres")
        @Email(message = "E-mail inválido")
        String email
) {
    public UpdateProfileRequest {
        name = name == null ? null : name.strip();
        email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}