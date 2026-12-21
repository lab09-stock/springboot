package lab09.stackflow.auth.service;

import lab09.stackflow.auth.dto.LoginRequest;
import lab09.stackflow.auth.dto.LoginResponse;
import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.InvalidRefreshTokenException;
import lab09.stackflow.user.dto.UserRequest;
import lab09.stackflow.user.dto.UserResponse;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /** Corpo da resposta + refresh token cru (que vai só no cookie). */
    public record AuthResult(LoginResponse body, String refreshToken) {}

    public AuthResult login(LoginRequest loginRequest) {
        String email = loginRequest.email().trim().toLowerCase();
        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, loginRequest.password())
            );

            UserEntity user = ((CustomUserDetails) auth.getPrincipal()).getUser();

            LoginResponse body = LoginResponse.bearer(
                    jwtService.generateToken(user),
                    jwtService.getExpirationSeconds()
            );
            return new AuthResult(body, refreshTokenService.create(user));

        } catch (BadCredentialsException e) {
            throw new BadCredentialsException("E-mail ou senha incorretos");
        }
    }

    // noRollbackFor: mantém a revogação em massa quando detecta reuso de token
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResult refresh(String rawRefreshToken) {
        var rotated = refreshTokenService.rotate(rawRefreshToken);

        LoginResponse body = LoginResponse.bearer(
                jwtService.generateToken(rotated.user()),   // user é LAZY: precisa da transação
                jwtService.getExpirationSeconds()
        );
        return new AuthResult(body, rotated.rawToken());
    }

    /**
     * Encerra a sessão: revoga o refresh token recebido no cookie.
     * Idempotente: sem cookie, token desconhecido ou já revogado não geram erro,
     * para o controller sempre conseguir limpar o cookie do navegador.
     */
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenService.revoke(rawRefreshToken);
    }

    public UserResponse register(UserRequest userRequest) {
        String email = userRequest.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }
        UserEntity userEntity = new UserEntity(
                userRequest.name(),
                email,
                userRequest.cpf(),
                userRequest.phone(),
                passwordEncoder.encode(userRequest.password())
        );
        userRepository.save(userEntity);

        return new UserResponse(userEntity);
    }
}