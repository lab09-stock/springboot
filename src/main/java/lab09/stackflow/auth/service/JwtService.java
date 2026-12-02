package lab09.stackflow.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.stereotype.Service;

@Service

public class JwtService {
    private final JwtEncoder jwtEncoder;
    private final Long expirationSeconds;

    public JwtService(JwtEncoder jwtEncoder,@Value("${security.jwt.expiration}") long expirationSeconds){
        this.jwtEncoder = jwtEncoder;
        this.expirationSeconds = expirationSeconds;
        System.out.println("JwtEncoder: " + jwtEncoder);
        System.out.println("Expiration: " + expirationSeconds);
    }

    // Vou precisar do User para criar o generateToken()


}