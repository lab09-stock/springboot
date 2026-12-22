package lab09.stackflow.user.services;

import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.UserNotFoundException;
import lab09.stackflow.user.dto.UpdateProfileRequest;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository userRepository;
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

    // ---------- updateProfile ----------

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
    void atualizaSoOEmailSemMexerNoNome() {
        userExists();
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ana@y.com", id)).thenReturn(false);
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        service.updateProfile(id, new UpdateProfileRequest(null, "ana@y.com"));

        assertEquals("Ana", user.getName());
        assertEquals("ana@y.com", user.getEmail());
    }

    @Test
    void permiteManterOProprioEmail() {
        userExists();
        // a checagem exclui o próprio usuário (IdNot), então o próprio e-mail não conta como duplicado
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("ana@x.com", id)).thenReturn(false);
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        assertDoesNotThrow(() -> service.updateProfile(id, new UpdateProfileRequest(null, "ana@x.com")));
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

    // ---------- consultas ----------

    @Test
    void findByIdRetornaOUsuario() {
        userExists();

        assertNotNull(service.findById(id));
    }

    @Test
    void findByIdInexistente() {
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> service.findById(id));
    }

    @Test
    void findAllListaTodos() {
        when(userRepository.findAll()).thenReturn(List.of(user));

        assertEquals(1, service.findAll().size());
    }

    @Test
    void findAllPaginado() {
        Pageable pageable = PageRequest.of(0, 10);
        when(userRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(user), pageable, 1));

        assertEquals(1, service.findAll(pageable).getTotalElements());
    }
}