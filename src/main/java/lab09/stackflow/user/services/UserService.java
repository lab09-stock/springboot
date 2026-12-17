package lab09.stackflow.user.services;

import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.exceptions.custom.InvalidCurrentPasswordException;
import lab09.stackflow.exceptions.custom.UserNotFoundException;
import lab09.stackflow.user.dto.ChangePasswordRequest;
import lab09.stackflow.user.dto.UpdateProfileRequest;
import lab09.stackflow.user.dto.UserResponse;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRevoker refreshTokenRevoker;

    public UserResponse findById(UUID id){
        UserEntity user = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
        return new UserResponse(user);
    }

    public List<UserResponse> findAll() {
        return userRepository.findAll()
                .stream()
                .map(UserResponse::new)
                .toList();
    }

    public Page<UserResponse> findAll(Pageable pageable) {
        return userRepository.findAll(pageable)
                .map(UserResponse::new);
    }

    @Transactional
    public UserResponse updateProfile(UUID id, UpdateProfileRequest request) {
        UserEntity user = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));

        if (request.name() != null) {
            user.setName(request.name());
        }

        if (request.email() != null) {
            if (userRepository.existsByEmailIgnoreCaseAndIdNot(request.email(), id)) {
                throw new EmailAlreadyExistsException();
            }
            user.setEmail(request.email());
        }

        try {
            // flush aqui para capturar a constraint unique em requisições concorrentes
            return new UserResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyExistsException();
        }
    }

    @Transactional
    public void changePassword(UUID id, ChangePasswordRequest request) {
        UserEntity user = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new InvalidCurrentPasswordException();
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        // grava antes do update em massa dos tokens, que pode limpar o contexto do JPA
        userRepository.saveAndFlush(user);
        refreshTokenRevoker.revokeAllByUserId(id);
    }
}