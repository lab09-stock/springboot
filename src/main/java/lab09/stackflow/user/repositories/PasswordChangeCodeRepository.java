package lab09.stackflow.user.repositories;

import jakarta.persistence.LockModeType;
import lab09.stackflow.user.entities.PasswordChangeCodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface PasswordChangeCodeRepository extends JpaRepository<PasswordChangeCodeEntity, UUID> {

    // lock para o contador de tentativas não ser burlado com requisições paralelas
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PasswordChangeCodeEntity c WHERE c.userId = :userId")
    Optional<PasswordChangeCodeEntity> findByUserIdForUpdate(@Param("userId") UUID userId);
}