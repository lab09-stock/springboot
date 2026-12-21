package lab09.stackflow.auth.resource;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lab09.stackflow.auth.dto.LoginRequest;
import lab09.stackflow.auth.dto.LoginResponse;
import lab09.stackflow.auth.dto.MeResponse;
import lab09.stackflow.auth.service.AuthService;
import lab09.stackflow.auth.service.RefreshCookieFactory;
import lab09.stackflow.exceptions.custom.InvalidRefreshTokenException;
import lab09.stackflow.user.dto.UserRequest;
import lab09.stackflow.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "Autenticação", description = "Cadastro, login, renovação e encerramento de sessão")
public class AuthResource {

    private static final String SET_COOKIE_DOC =
            "refresh_token: HttpOnly, Path=/auth, SameSite e Secure conforme o ambiente";

    private final AuthService authService;
    private final RefreshCookieFactory cookies;

    // Rota de Cadastro
    @PostMapping("/register")
    @Operation(summary = "Cadastra um novo usuário")
    @ApiResponse(responseCode = "200", description = "Usuário criado")
    @ApiResponse(responseCode = "409", description = "E-mail já cadastrado", content = @Content)
    public ResponseEntity<UserResponse> register(@RequestBody @Valid UserRequest userRequest) {
        return ResponseEntity.ok().body(authService.register(userRequest));
    }

    // Rota de Login: access token no corpo, refresh token no cookie HttpOnly
    @PostMapping("/login")
    @Operation(summary = "Autentica o usuário",
            description = "Devolve o access token (JWT) no corpo e o refresh token apenas no cookie HttpOnly.")
    @ApiResponse(responseCode = "200", description = "Autenticado",
            headers = @Header(name = "Set-Cookie", description = SET_COOKIE_DOC))
    @ApiResponse(responseCode = "401", description = "E-mail ou senha incorretos", content = @Content)
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest loginRequest) {
        return withRefreshCookie(authService.login(loginRequest));
    }

    // Rotação: valida o cookie, revoga o token usado e emite um novo par
    @PostMapping("/refresh")
    @Operation(summary = "Renova o access token",
            description = "Lê o refresh token do cookie, rotaciona e devolve novo access token e novo cookie. "
                    + "Reuso de um token já rotacionado revoga todas as sessões do usuário. "
                    + "No Swagger UI o cookie é enviado automaticamente pelo navegador após o login.")
    @ApiResponse(responseCode = "200", description = "Token renovado",
            headers = @Header(name = "Set-Cookie", description = SET_COOKIE_DOC))
    @ApiResponse(responseCode = "401", description = "Cookie ausente, inválido, expirado ou reutilizado "
            + "(o cookie é removido na resposta)", content = @Content)
    @ApiResponse(responseCode = "403", description = "Origin não permitida", content = @Content)
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = RefreshCookieFactory.NAME, required = false) String raw) {

        if (raw == null || raw.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            return withRefreshCookie(authService.refresh(raw));
        } catch (InvalidRefreshTokenException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
                    .build();
        }
    }

    // Revoga o refresh token atual e limpa o cookie
    @PostMapping("/logout")
    @Operation(summary = "Encerra a sessão",
            description = "Revoga o refresh token da sessão atual e remove o cookie (Max-Age=0). "
                    + "Idempotente: responde 204 mesmo sem cookie ou com token já revogado. "
                    + "Não exige access token, que pode já ter expirado.")
    @ApiResponse(responseCode = "204", description = "Sessão encerrada; cookie removido",
            headers = @Header(name = "Set-Cookie", description = "refresh_token vazio com Max-Age=0"))
    @ApiResponse(responseCode = "403", description = "Origin não permitida", content = @Content)
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookieFactory.NAME, required = false) String raw) {

        authService.logout(raw);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
                .build();
    }

    // Retorna o usuário dono do token enviado
    @GetMapping("/me")
    @Operation(summary = "Dados do usuário autenticado",
            description = "Requer access token válido no header Authorization: Bearer.")
    @ApiResponse(responseCode = "200", description = "Usuário do token")
    @ApiResponse(responseCode = "401", description = "Token ausente, inválido ou expirado", content = @Content)
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(new MeResponse(
                jwt.getSubject(),
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("role")
        ));
    }

    private ResponseEntity<LoginResponse> withRefreshCookie(AuthService.AuthResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(result.refreshToken()).toString())
                .body(result.body());
    }
}