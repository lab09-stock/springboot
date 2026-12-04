# StackFlow (lab09)

API REST com autenticação via JWT, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator)
- Spring Security OAuth2 Resource Server
- PostgreSQL 17
- JWT assinado com HS256 (Nimbus)
- Flyway (previsto para gerenciamento de migrations)
- springdoc-openapi (Swagger UI)
- Maven (wrapper incluso: `mvnw`)

## Pré-requisitos

- JDK 25 ou superior
- PostgreSQL rodando em `localhost:5432`
- Git
- (Opcional) Postman ou Swagger para testar

Não é necessário instalar o Maven, pois o projeto utiliza o Maven Wrapper.

## 1. Clonar o projeto

```bash
git clone <url-do-repositorio>
cd lab09
```

## 2. Criar os bancos de dados

No `psql` ou pgAdmin, crie o banco principal:

```sql
CREATE DATABASE lab09;
```

Para os testes automatizados, crie também um banco separado:

```sql
CREATE DATABASE lab09_test;
```

Os testes utilizam o banco `lab09_test`, evitando alterações nos dados do banco principal.

## 3. Configurar as variáveis de ambiente

Crie um arquivo `.env` na raiz do projeto:

```properties
DB_URL=jdbc:postgresql://localhost:5432/lab09
DB_USERNAME=postgres
DB_PASSWORD=SUA_SENHA
JWT_SECRET=SUA_CHAVE_BASE64
```

O arquivo `application.properties` importa automaticamente o `.env`, caso ele exista:

```properties
spring.config.import=optional:file:.env[.properties]
```

As variáveis utilizadas pela aplicação são:

| Variável | Descrição |
|---|---|
| `DB_URL` | URL de conexão com o PostgreSQL |
| `DB_USERNAME` | Usuário do banco |
| `DB_PASSWORD` | Senha do banco |
| `JWT_SECRET` | Segredo utilizado para assinar os tokens JWT |

> Nunca commite o arquivo `.env` nem credenciais reais. Mantenha-o no `.gitignore`.

### Segredo do JWT

O segredo precisa estar em Base64 e, após decodificado, possuir pelo menos 32 bytes (256 bits), para utilização com HS256.

Gere uma chave com:

```bash
openssl rand -base64 32
```

A propriedade `security.jwt.expiration` define o tempo de validade do token em segundos. O valor `3600` representa 1 hora.

## 4. Configuração do banco de dados

O Hibernate está configurado com:

```properties
spring.jpa.hibernate.ddl-auto=update
```

Essa configuração permite que o Hibernate atualize automaticamente o schema do banco de dados conforme as entidades JPA.

## 5. Criar um usuário para login

Caso ainda não exista endpoint de cadastro, insira um usuário diretamente no banco.

A senha precisa estar armazenada em hash BCrypt.

No PostgreSQL, você pode utilizar a extensão `pgcrypto`:

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;
```

Insira o usuário:

```sql
INSERT INTO users (
    id,
    name,
    email,
    cpf,
    phone,
    password,
    role
)
VALUES (
    gen_random_uuid(),
    'Usuário Teste',
    'user@test.com',
    '12345678901',
    '83999999999',
    crypt('123456', gen_salt('bf', 10)),
    'MANAGER'
);
```

O e-mail deve estar em minúsculas, pois o login normaliza o e-mail antes da autenticação.

A role inserida deve existir no enum `UserRole` do projeto.

## 6. Executar a aplicação

No Linux ou macOS:

```bash
./mvnw spring-boot:run
```

No Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

Ou pelo IntelliJ, execute a classe `StackflowApplication`.

A API estará disponível em:

http://localhost:8080

## 7. Documentação da API

A documentação interativa está disponível pelo Swagger UI:

http://localhost:8080/swagger-ui/index.html

No Swagger, você pode visualizar os endpoints, consultar os contratos da API e executar requisições.

## 8. Testar a autenticação

### Pelo Swagger

Procure `POST /auth/login`, clique em **Try it out** e envie:

```json
{
  "email": "user@test.com",
  "password": "123456"
}
```

### Pelo curl

```bash
curl -i -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"user@test.com","password":"123456"}'
```

### Resposta esperada (200)

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 3600
}
```

### Utilizar o token

Nas rotas protegidas, envie o header:

```http
Authorization: Bearer <accessToken>
```

### Respostas de erro

| Situação | Status |
|---|---|
| E-mail ou senha incorretos | 401 - Unauthorized |
| E-mail mal formatado ou campos vazios | 400 - Bad Request |

No Postman, deixe a aba **Authorization** em **No Auth** ao chamar o login. Um `Authorization: Bearer` herdado da collection pode fazer o Spring Security rejeitar a requisição antes de chegar ao endpoint.

## 9. Health Check

A aplicação disponibiliza um endpoint para verificar seu estado de funcionamento:

```http
GET /health
```

Resposta esperada:

```json
{
  "status": "UP"
}
```

## 10. Executar os testes

### Configurar o perfil de teste

Crie o arquivo:

`src/test/resources/application-test.properties`

Exemplo de configuração para utilizar o banco separado:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/lab09_test
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}

spring.jpa.hibernate.ddl-auto=create-drop

spring.flyway.enabled=false

security.jwt.secret=<chave em Base64>
security.jwt.expiration=3600
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`.
- Hibernate `create-drop`, que cria as tabelas ao iniciar o contexto e as remove ao encerrá-lo.
- Flyway desabilitado.
- Segredo JWT próprio para testes.

### Executar os testes

```bash
./mvnw test
```

No Windows PowerShell:

```powershell
.\mvnw.cmd test
```

Ou, no IntelliJ, execute a classe `AuthResourceTest`.

Os testes cobrem:

- Login válido e validação das claims do JWT.
- E-mail com letras maiúsculas.
- Senha incorreta.
- E-mail inexistente.
- E-mail inválido.
- Corpo da requisição vazio.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `relation "users" does not exist` | Tabela não criada ou banco incorreto |
| Erro de autenticação do PostgreSQL | Usuário ou senha incorretos |
| Erro ao subir sobre o segredo JWT | Segredo não está em Base64 ou possui menos de 32 bytes |
| Login retorna 401 com dados corretos | Senha não está em hash BCrypt, e-mail com maiúsculas ou header `Authorization` indevido |
| Erro de conexão com o banco | PostgreSQL desligado ou `DB_URL` incorreta |
| `Could not find a valid Docker environment` | Algum teste exige Docker/Testcontainers e o Docker não está disponível |

---

Desenvolvido como projeto de estudo de desenvolvimento Back-End com Java e Spring Boot.