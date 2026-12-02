package lab09.stackflow.auth.service;

import lab09.stackflow.auth.dto.LoginRequest;
import lab09.stackflow.auth.dto.LoginResponse;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;

    public LoginResponse login(LoginRequest loginRequest) {
        String email = loginRequest.email().trim().toLowerCase();
        // autenticação
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, loginRequest.password()));
        // Procura usuário pelo email
        UserEntity user = userRepository.findByEmail(email).orElseThrow(() -> new IllegalArgumentException());

        String accessToken = jwtService.generateToken(user);

        return LoginResponse.bearer(accessToken, jwtService.getExpirationSeconds());
    }
}
