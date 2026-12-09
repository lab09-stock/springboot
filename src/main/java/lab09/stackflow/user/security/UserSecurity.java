package lab09.stackflow.user.security;

import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("userSecurity")
@RequiredArgsConstructor
public class UserSecurity {

    private final UserRepository userRepository;

    public boolean isOwner(UUID userId, Authentication authentication) {

        return userRepository.findById(userId)
                .map(user -> user.getEmail()
                        .equalsIgnoreCase(authentication.getName()))
                .orElse(false);
    }
}
