package lab09.stackflow.user.dto;

import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.enums.UserRole;

import java.util.UUID;

public record UserResponse(
        UUID id,
        String name,
        String email,
        String cpf,
        String phone,
        UserRole role
) {
    public UserResponse(UserEntity userEntity) {
        this(userEntity.getId(),
                userEntity.getName(),
                userEntity.getEmail(),
                userEntity.getCpf(),
                userEntity.getPhone(),
                userEntity.getRole());
    }
}
