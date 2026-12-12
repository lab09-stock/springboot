package lab09.stackflow.auth.service;

import lab09.stackflow.auth.dto.LoginRequest;
import lab09.stackflow.auth.dto.LoginResponse;
import lab09.stackflow.exceptions.custom.EmailAlreadyExistsException;
import lab09.stackflow.user.dto.UserRequest;
import lab09.stackflow.user.dto.UserResponse;
import lab09.stackflow.user.entities.UserEntity;
import lab09.stackflow.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public LoginResponse login(LoginRequest loginRequest) {
        String email = loginRequest.email().trim().toLowerCase();
        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, loginRequest.password())
            );

            UserEntity user = ((CustomUserDetails) auth.getPrincipal()).getUser();
            String accessToken = jwtService.generateToken(user);

            return LoginResponse.bearer(accessToken, jwtService.getExpirationSeconds());

        } catch (BadCredentialsException e) {
            throw new BadCredentialsException("E-mail ou senha incorretos");
        }
    }

    public UserResponse register(UserRequest userRequest){
        String email = userRequest.email().trim().toLowerCase();
        if(userRepository.existsByEmail(email)){
            throw new EmailAlreadyExistsException();
        }
         UserEntity userEntity = new UserEntity(
                 userRequest.name(),
                 email,
                 userRequest.cpf(),
                 userRequest.phone(),
                 passwordEncoder.encode(userRequest.password())
         );
         userRepository.save(userEntity);

         return new UserResponse(userEntity);
    }
}
