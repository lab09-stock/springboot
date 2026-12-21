
package lab09.stackflow.exceptions.handler;

import jakarta.servlet.http.HttpServletRequest;
import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.InvalidCurrentPasswordException;
import lab09.stackflow.exceptions.custom.SamePasswordException;
import lab09.stackflow.exceptions.custom.UserNotFoundException;
import lab09.stackflow.exceptions.dto.StandardError;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // Erro de validação dos campos da requisição
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<StandardError> validation(
            MethodArgumentNotValidException e,
            HttpServletRequest request) {

        String message = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining("; "));

        return build(
                HttpStatus.BAD_REQUEST,
                "Validation error",
                message,
                request
        );
    }

    // Falha na autenticação
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<StandardError> authentication(
            AuthenticationException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.UNAUTHORIZED,
                "Authentication error",
                "Authentication failed.",
                request
        );
    }

    // Token inválido ou expirado
    @ExceptionHandler(OAuth2AuthenticationException.class)
    public ResponseEntity<StandardError> invalidToken(
            OAuth2AuthenticationException e,
            HttpServletRequest request) {

        String description = e.getError().getDescription();

        boolean expired = description != null
                && description.toLowerCase().contains("expired");

        return expired
                ? build(
                HttpStatus.UNAUTHORIZED,
                "Token expired",
                "Token expired. Please log in again.",
                request
        )
                : build(
                HttpStatus.UNAUTHORIZED,
                "Invalid token",
                "Invalid token.",
                request
        );
    }

    // Usuário autenticado, mas sem permissão
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<StandardError> forbidden(
            AccessDeniedException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                "You do not have permission to access this resource.",
                request
        );
    }

    // E-mail ou senha incorretos
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<StandardError> badCredentials(
            BadCredentialsException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.UNAUTHORIZED,
                "Bad credentials",
                "Invalid email or password.",
                request
        );
    }

    // Usuário não encontrado
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<StandardError> userNotFound(
            UserNotFoundException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.NOT_FOUND,
                "User not found",
                e.getMessage(),
                request
        );
    }

    // E-mail já cadastrado
    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<StandardError> emailAlreadyExists(
            EmailAlreadyExistsException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.CONFLICT,
                "Email already exists",
                e.getMessage(),
                request
        );
    }

    // Senha atual incorreta
    @ExceptionHandler(InvalidCurrentPasswordException.class)
    public ResponseEntity<StandardError> invalidCurrentPassword(
            InvalidCurrentPasswordException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.BAD_REQUEST,
                "Invalid current password",
                e.getMessage(),
                request
        );
    }

    // Nova senha igual à senha atual
    @ExceptionHandler(SamePasswordException.class)
    public ResponseEntity<StandardError> samePassword(
            SamePasswordException e,
            HttpServletRequest request) {

        return build(
                HttpStatus.BAD_REQUEST,
                "Same password",
                e.getMessage(),
                request
        );
    }

    // Construtor padronizado de respostas de erro
    private ResponseEntity<StandardError> build(
            HttpStatus status,
            String error,
            String message,
            HttpServletRequest request) {

        StandardError err = new StandardError(
                System.currentTimeMillis(),
                status.value(),
                error,
                message,
                request.getRequestURI()
        );

        return ResponseEntity.status(status).body(err);
    }
}
