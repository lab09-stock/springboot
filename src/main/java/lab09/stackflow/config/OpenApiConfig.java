package lab09.stackflow.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("StackFlow API")
                        .version("1.0.0")
                        .description("API REST desenvolvida com Spring Boot.\n" + "\n" +
                                "Disponibiliza funcionalidades de autenticação,\n" +
                                "gerenciamento de usuários e controle de acesso\n" +
                                "utilizando JWT")) .components(new Components()
                        .addSecuritySchemes("bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("Informe o token JWT")))

                .addSecurityItem(new SecurityRequirement()
                        .addList("bearerAuth"));
    }
}