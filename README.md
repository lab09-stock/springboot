# StackFlow (lab09)

API REST com autenticação via JWT, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator)
- Spring Security OAuth2 Resource Server
- PostgreSQL 17
- JWT assinado com RS256 (Nimbus)
- Flyway (previsto para gerenciamento de migrations)
- springdoc-openapi (Swagger UI)
- Maven (wrapper incluso: `mvnw`)

## Pré-requisitos

- JDK 25 ou superior
- PostgreSQL rodando em `localhost:5432`
- OpenSSL para geração das chaves RSA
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

## 3. Gerar as chaves RSA

O projeto utiliza o algoritmo **RS256**, que trabalha com um par de chaves assimétricas:

- `private.pem`: utilizada pelo Spring Boot para assinar os tokens JWT. Deve permanecer secreta.
- `public.pem`: utilizada para verificar a assinatura dos tokens. Pode ser compartilhada com outros serviços, como o Node.js.

Na raiz do projeto, crie a pasta `keys`:

```bash
mkdir keys
```

Gere a chave privada:

```bash
openssl genpkey -algorithm RSA -out keys/private.pem -pkeyopt rsa_keygen_bits:2048
```

Gere a chave pública correspondente:

```bash
openssl pkey -in keys/private.pem -pubout -out keys/public.pem
```

A estrutura esperada será:

```text
lab09/
├── keys/
│   ├── private.pem
│   └── public.pem
├── src/
├── .env
├── .gitignore
└── pom.xml
```

**Importante:** nunca envie `private.pem` ao GitHub. A chave pública pode ser compartilhada com os microsserviços responsáveis pela validação dos tokens.

O `.gitignore` deve conter:

```gitignore
.env
keys/private.pem
```

### Compartilhamento da chave pública

O arquivo `keys/public.pem` pode ser disponibilizado aos outros serviços da arquitetura.

Por exemplo, o serviço Node.js utiliza essa chave para validar os JWTs emitidos pelo Spring Boot, sem precisar conhecer a chave privada.

## 4. Configurar as variáveis de ambiente

Crie um arquivo `.env` na raiz do projeto:

```properties
DB_URL=jdbc:postgresql://localhost:5432/lab09
DB_USERNAME=postgres
DB_PASSWORD=SUA_SENHA

JWT_PRIVATE_KEY_PATH=./keys/private.pem
JWT_PUBLIC_KEY_PATH=./keys/public.pem
JWT_EXPIRATION=3600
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
| `JWT_PRIVATE_KEY_PATH` | Caminho da chave privada RSA |
| `JWT_PUBLIC_KEY_PATH` | Caminho da chave pública RSA |
| `JWT_EXPIRATION` | Tempo de validade do token em segundos |

A propriedade `security.jwt.expiration` define o tempo de validade do token. O valor `3600` representa 1 hora.

> Nunca commite o arquivo `.env` nem credenciais reais. Mantenha-o no `.gitignore`.

## 5. Configuração do banco de dados

O Hibernate está configurado com:

```properties
spring.jpa.hibernate.ddl-auto=update
```

Essa configuração permite que o Hibernate atualize automaticamente o schema do banco de dados conforme as entidades JPA.

## 6. Criar um usuário para login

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

## 7. Executar a aplicação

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

## 8. Documentação da API

A documentação interativa está disponível pelo Swagger UI:

http://localhost:8080/swagger-ui/index.html

No Swagger, você pode visualizar os endpoints, consultar os contratos da API e executar requisições.

## 9. Testar a autenticação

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
  "accessToken": "eyJhbGciOiJSUzI1NiJ9...",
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

## 10. Integração com outros microsserviços

A autenticação utiliza o algoritmo RS256, permitindo que outros serviços validem os tokens emitidos pelo Spring Boot sem compartilhar a chave privada.

O fluxo de autenticação funciona da seguinte forma:

1. O usuário realiza login no Spring Boot.
2. O Spring Boot valida as credenciais e gera o JWT utilizando `private.pem`.
3. O token é retornado ao cliente.
4. O cliente envia o token nas requisições aos outros microsserviços.
5. Os serviços utilizam `public.pem` para verificar a assinatura do JWT.

O contrato de autenticação utiliza:

| Claim | Descrição |
|---|---|
| `iss` | Emissor: `https://stackflow.com` |
| `sub` | Identificação do usuário (e-mail) |
| `name` | Nome do usuário |
| `role` | Papel do usuário |
| `iat` | Data de emissão |
| `exp` | Data de expiração |

Os serviços consumidores devem validar a assinatura, o algoritmo RS256, o emissor e a expiração do token.

## 11. Health Check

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

## 12. Executar os testes

### Configurar o perfil de teste

O perfil de teste deve utilizar o banco separado `lab09_test` e as mesmas chaves RSA configuradas para a aplicação.

Exemplo de configuração em `application-test.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/lab09_test
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=org.postgresql.Driver

spring.jpa.hibernate.ddl-auto=create-drop

spring.flyway.enabled=false

security.jwt.private-key=file:${JWT_PRIVATE_KEY_PATH}
security.jwt.public-key=file:${JWT_PUBLIC_KEY_PATH}
security.jwt.expiration=${JWT_EXPIRATION}
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`.
- Hibernate `create-drop`, que cria as tabelas ao iniciar o contexto e as remove ao encerrá-lo.
- Flyway desabilitado.
- Chaves RSA configuradas pelas variáveis de ambiente.

### Executar os testes

```bash
./mvnw test
```

No Windows PowerShell:

```powershell
.\mvnw.cmd test
```

Ou, no IntelliJ, execute as classes de teste do projeto.

Os testes cobrem funcionalidades de autenticação, geração e validação de JWT, incluindo:

- Login válido e validação das claims do JWT.
- E-mail com letras maiúsculas.
- Senha incorreta.
- E-mail inexistente.
- E-mail inválido.
- Corpo da requisição vazio.
- Geração e validação de tokens com RS256.
- Rejeição de tokens expirados ou com assinatura inválida.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `relation "users" does not exist` | Tabela não criada ou banco incorreto |
| Erro de autenticação do PostgreSQL | Usuário ou senha incorretos |
| Erro ao carregar as chaves RSA | Caminho incorreto ou arquivos inexistentes |
| Erro ao gerar o JWT | Chave privada inválida ou incompatível |
| Login retorna 401 com dados corretos | Senha não está em hash BCrypt, e-mail com maiúsculas ou header `Authorization` indevido |
| Erro de conexão com o banco | PostgreSQL desligado ou `DB_URL` incorreta |
| `Could not find a valid Docker environment` | Algum teste exige Docker/Testcontainers e o Docker não está disponível |

---

Desenvolvido como projeto de estudo de desenvolvimento Back-End com Java e Spring Boot.
