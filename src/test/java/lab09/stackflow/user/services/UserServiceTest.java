package lab09.stackflow.user.services;

import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.InvalidCurrentPasswordException;
import lab09.stackflow.exceptions.custom.UserNotFoundException;
import lab09.stackflow.user.dto.ChangePasswordRequest;
import lab09.stackflow.user.dto.UpdateProfileRequest;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock RefreshTokenRevoker refreshTokenRevoker;
    @InjectMocks UserService service;

    final UUID id = UUID.randomUUID();
    UserEntity user;

    @BeforeEach
    void setUp() {
        user = new UserEntity("Ana", "ana@x.com", "12345678901", "83999999999", "hash-antigo");
        user.setId(id);
    }

    private void userExists() {
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
    }

    @Test
    void atualizaNomeEEmail() {
        userExists();
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        service.updateProfile(id, new UpdateProfileRequest("Ana Maria", "ana@y.com"));

        assertEquals("Ana Maria", user.getName());
        assertEquals("ana@y.com", user.getEmail());
    }

    @Test
    void camposAusentesNaoSaoAlterados() {
        userExists();
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        service.updateProfile(id, new UpdateProfileRequest("Ana Maria", null));

        assertEquals("ana@x.com", user.getEmail());
        verify(userRepository, never()).existsByEmailIgnoreCaseAndIdNot(any(), any());
    }

    @Test
    void rejeitaEmailDuplicado() {
        userExists();
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("bia@x.com", id)).thenReturn(true);

        assertThrows(EmailAlreadyExistsException.class,
                () -> service.updateProfile(id, new UpdateProfileRequest(null, "bia@x.com")));
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void traduzViolacaoDeUnicidadeConcorrente() {
        userExists();
        when(userRepository.saveAndFlush(user)).thenThrow(new DataIntegrityViolationException("unique"));

        assertThrows(EmailAlreadyExistsException.class,
                () -> service.updateProfile(id, new UpdateProfileRequest(null, "bia@x.com")));
    }

    @Test
    void usuarioInexistente() {
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class,
                () -> service.updateProfile(id, new UpdateProfileRequest("Ana", null)));
    }

    @Test
    void trocaSenhaComHashERevogaTokens() {
        userExists();
        when(passwordEncoder.matches("atual123", "hash-antigo")).thenReturn(true);
        when(passwordEncoder.encode("nova12345")).thenReturn("hash-novo");

        service.changePassword(id, new ChangePasswordRequest("atual123", "nova12345"));

        assertEquals("hash-novo", user.getPassword());
        InOrder order = inOrder(userRepository, refreshTokenRevoker);
        order.verify(userRepository).saveAndFlush(user);
        order.verify(refreshTokenRevoker).revokeAllByUserId(id);
    }

    @Test
    void senhaAtualErradaNaoAlteraNada() {
        userExists();
        when(passwordEncoder.matches("errada", "hash-antigo")).thenReturn(false);

        assertThrows(InvalidCurrentPasswordException.class,
                () -> service.changePassword(id, new ChangePasswordRequest("errada", "nova12345")));

        assertEquals("hash-antigo", user.getPassword());
        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(refreshTokenRevoker);
    }
}