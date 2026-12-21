package lab09.stackflow.config;

import lab09.stackflow.exceptions.SecurityExceptionDelegate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final SecurityExceptionDelegate securityExceptionDelegate;
    private final List<String> allowedOrigins;

    public SecurityConfig(SecurityExceptionDelegate securityExceptionDelegate,
                          @Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        this.securityExceptionDelegate = securityExceptionDelegate;
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // usa o bean CorsConfigurationSource (CorsConfig); precisa vir antes da autorização
                .cors(Customizer.withDefaults())
                // API stateless: JWT no header Authorization. Os endpoints que usam cookie
                // (/auth/refresh e /auth/logout) são protegidos por SameSite + OriginCheckFilter.
                .csrf(csrf -> csrf.disable())
                // instanciado aqui (não é @Component) para rodar só dentro da cadeia do Security
                .addFilterBefore(new OriginCheckFilter(allowedOrigins), UsernamePasswordAuthenticationFilter.class)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // ---------- Rotas públicas ----------
                        .requestMatchers(HttpMethod.POST,
                                "/auth/login", "/auth/register", "/auth/refresh", "/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, "/auth/public-key").permitAll()
                        .requestMatchers("/health", "/error").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .anyRequest().authenticated()
                )
                // extrai o header Authorization, valida assinatura/exp com o JwtDecoder e popula o SecurityContext.
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(securityExceptionDelegate)  // token inválido/expirado -> 401
                        .accessDeniedHandler(securityExceptionDelegate) // sem permissão -> 403
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityExceptionDelegate)  // sem token -> 401
                        .accessDeniedHandler(securityExceptionDelegate)
                )
                .build();
    }
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}