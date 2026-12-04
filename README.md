# StackFlow (lab09)

API REST com autenticação via JWT, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator)
- PostgreSQL 17
- JWT assinado com HS256 (Nimbus)
- springdoc-openapi (Swagger UI)
- Maven (wrapper incluso: `mvnw`)

## Pré-requisitos

- JDK 25 ou superior
- PostgreSQL rodando em `localhost:5432`
- Git
- (Opcional) Postman ou Swagger para testar

Não é necessário instalar o Maven, o projeto utiliza o wrapper.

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

Os testes utilizam o banco `lab09_test` e apagam os registros da tabela `users` antes de cada execução.

## 3. Configurar a aplicação

Configure as variáveis de ambiente ou o arquivo `.env` utilizado pelo projeto.

Exemplo de `.env`:

```properties
DB_USERNAME=postgres
DB_PASSWORD=SUA_SENHA
SECURITY_JWT_SECRET=SUA_CHAVE_BASE64
```

No `application.properties`, configure:

```properties
spring.config.import=optional:file:.env[.properties]

spring.datasource.url=jdbc:postgresql://localhost:5432/lab09
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}

spring.jpa.hibernate.ddl-auto=validate

# JWT
security.jwt.secret=${SECURITY_JWT_SECRET}
security.jwt.expiration=3600
```

> Nunca commite o arquivo `.env` nem credenciais reais. Adicione o arquivo ao `.gitignore`.

### Segredo do JWT

- Precisa estar em Base64 e decodificar para pelo menos 32 bytes (256 bits).
- Gere uma chave com:

```bash
openssl rand -base64 32
```

- `security.jwt.expiration` é definido em segundos (`3600` = 1 hora).

## 4. Criar a tabela de usuários

O Flyway está desabilitado temporariamente. Portanto, a tabela `users` deve ser criada manualmente no banco `lab09`.

Conecte-se ao banco:

```sql
\c lab09
```

Execute o SQL:

```sql
CREATE TABLE users (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(254) NOT NULL,
    cpf VARCHAR(11) NOT NULL,
    phone VARCHAR(15) NOT NULL,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(255) NOT NULL
);
```

A aplicação utiliza:

```properties
spring.jpa.hibernate.ddl-auto=validate
```

Esse modo verifica se as tabelas e colunas correspondem às entidades JPA, mas não cria nem altera o schema.

## 5. Criar um usuário para login

Ainda não há endpoint de cadastro, então insira um usuário diretamente no banco.

A senha precisa estar em hash BCrypt. No PostgreSQL, você pode utilizar a extensão `pgcrypto`:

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

## 6. Rodar a aplicação

```bash
./mvnw spring-boot:run
```

No Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

Ou pelo IntelliJ, execute a classe `StackflowApplication`.

A API sobe em:

`http://localhost:8080`

## 7. Testar o login

### Pelo Swagger

Abra:

`http://localhost:8080/swagger-ui/index.html`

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

### Usar o token

Nas rotas protegidas, envie o header:

```http
Authorization: Bearer <accessToken>
```

### Respostas de erro

| Situação | Status |
|---|---|
| E-mail ou senha incorretos | 401 (`Credenciais inválidas`) |
| E-mail mal formatado ou campos vazios | 400 (`Validation error`) |

No Postman, deixe a aba **Authorization** em **No Auth** ao chamar o login. Um `Authorization: Bearer` herdado da collection pode fazer o Spring Security rejeitar a requisição antes de chegar ao endpoint.

## 8. Rodar os testes

### Configurar o perfil de teste

Crie o arquivo:

`src/test/resources/application-test.properties`

```properties
spring.config.import=optional:file:.env[.properties]

spring.datasource.url=jdbc:postgresql://localhost:5432/lab09_test
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}

spring.jpa.hibernate.ddl-auto=create-drop

spring.flyway.enabled=false

security.jwt.secret=<chave em Base64>
security.jwt.expiration=3600
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`
- Hibernate `create-drop`, que cria as tabelas ao iniciar o contexto e as remove ao encerrá-lo
- Flyway desabilitado
- Segredo JWT próprio para testes

### Executar os testes

```bash
./mvnw test
```

Ou, no IntelliJ, execute `AuthResourceTest`.

Os testes cobrem:

- Login válido e validação das claims do JWT
- E-mail com letras maiúsculas
- Senha incorreta
- E-mail inexistente
- E-mail inválido
- Corpo da requisição vazio

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `Schema validation: missing table [users]` | A tabela `users` não foi criada no banco principal |
| `relation "users" does not exist` | Banco incorreto ou tabela ausente |
| Erro de autenticação do PostgreSQL | Usuário ou senha incorretos nas configurações |
| Erro ao subir sobre o segredo JWT | Segredo não está em Base64 ou tem menos de 32 bytes |
| Login retorna 401 com dados corretos | Senha não está em hash BCrypt, e-mail com maiúsculas ou header `Authorization` indevido |
| `Could not find a valid Docker environment` | Você executou `TestLab09Application` sem o Docker aberto |
