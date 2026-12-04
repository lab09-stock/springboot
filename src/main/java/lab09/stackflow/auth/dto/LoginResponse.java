package lab09.stackflow.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record LoginResponse(
        @NotBlank
        String accessToken,
        @NotBlank
        String tokenType,
        @Positive
        Long expiresInSeconds
) {
    public static LoginResponse bearer(String accessToken,long expiresInSeconds) {
        return new LoginResponse(accessToken, "Bearer", expiresInSeconds);
    }
}
