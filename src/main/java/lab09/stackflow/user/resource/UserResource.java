package lab09.stackflow.user.resource;

import jakarta.validation.Valid;
import lab09.stackflow.auth.service.RefreshCookieFactory;
import lab09.stackflow.user.dto.ConfirmPasswordChangeRequest;
import lab09.stackflow.user.dto.RequestPasswordChangeRequest;
import lab09.stackflow.user.dto.UpdateProfileRequest;
import lab09.stackflow.user.dto.UserResponse;
import lab09.stackflow.user.services.PasswordChangeService;
import lab09.stackflow.user.services.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserResource {

    private final UserService userService;
    private final PasswordChangeService passwordChangeService;
    private final RefreshCookieFactory refreshCookieFactory;

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER') or @userSecurity.isOwner(#id, authentication)")
    public ResponseEntity<UserResponse> findById(@PathVariable UUID id){
        return ResponseEntity.ok(userService.findById(id));
    }
    @PreAuthorize("hasRole('MANAGER')")
    @GetMapping
    public ResponseEntity<?> findAll(
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "0") int page) {

        if (size == null) {
            return ResponseEntity.ok(userService.findAll());
        }

        Pageable pageable = PageRequest.of(page, size);

        return ResponseEntity.ok(userService.findAll(pageable));
    }

    @PatchMapping("/me")
    public ResponseEntity<UserResponse> updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(userService.updateProfile(currentUserId(jwt), request));
    }

    /** Passo 1: envia nova senha + confirmação; o backend manda o código por e-mail. */
    @PostMapping("/me/password/code")
    public ResponseEntity<Void> requestPasswordChangeCode(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RequestPasswordChangeRequest request) {
        passwordChangeService.requestCode(currentUserId(jwt), request);
        return ResponseEntity.noContent().build();
    }

    /** Passo 2: envia o código; se bater, a senha é trocada e as sessões são encerradas. */
    @PatchMapping("/me/password")
    public ResponseEntity<Void> confirmPasswordChange(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ConfirmPasswordChangeRequest request) {
        passwordChangeService.confirm(currentUserId(jwt), request);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookieFactory.clear().toString())
                .build();
    }

    private static UUID currentUserId(Jwt jwt) {
        String uid = jwt.getClaimAsString("uid");
        if (uid == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        try {
            return UUID.fromString(uid);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }
}