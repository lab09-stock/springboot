package lab09.stackflow.user.services;

import java.util.UUID;

/** Deve ser implementada pelo componente que gerencia os Refresh Tokens. */
public interface RefreshTokenRevoker {
    void revokeAllByUserId(UUID userId);
}