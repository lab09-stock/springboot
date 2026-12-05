package lab09.stackflow.auth.resource;

import jakarta.validation.Valid;
import lab09.stackflow.auth.dto.LoginRequest;
import lab09.stackflow.auth.dto.LoginResponse;
import lab09.stackflow.auth.dto.MeResponse;
import lab09.stackflow.auth.service.AuthService;
import lab09.stackflow.user.dto.UserRequest;
import lab09.stackflow.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthResource{
    private final AuthService authService;

    // Rota de Cadastro
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@RequestBody @Valid UserRequest userRequest){
        return ResponseEntity.ok().body(authService.register(userRequest));
    }

    // Rota de Login
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest loginRequest){
        return ResponseEntity.ok().body(authService.login(loginRequest));
    }

    // Retorna o usuário dono do token enviado
    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(new MeResponse(
                jwt.getSubject(),
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("role")
        ));
    }
}
