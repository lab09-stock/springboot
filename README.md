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

Os outros serviços da arquitetura (por exemplo, o Node.js) precisam da chave pública para validar os JWTs emitidos pelo Spring Boot, sem conhecer a chave privada. Há duas formas de obtê-la:

- **Pelo endpoint da API (recomendado):** `GET /auth/public-key` devolve a chave em formato PEM. Veja a seção [Integração com outros microsserviços](#11-integração-com-outros-microsserviços).
- **Pelo arquivo:** copiando `keys/public.pem`.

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

## 6. Criar um usuário

Há duas formas de criar um usuário para fazer login.

### Opção 1: pelo endpoint de cadastro (recomendado)

Com a aplicação em execução (veja a [seção 7](#7-executar-a-aplicação)), utilize `POST /auth/register`. A rota é pública e a senha é armazenada com hash BCrypt automaticamente.

Pelo curl:

```bash
curl -i -X POST http://localhost:8080/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Usuário Teste",
    "email": "user@test.com",
    "cpf": "12345678901",
    "phone": "83999999999",
    "password": "senha1234"
  }'
```

Ou pelo Swagger: procure `POST /auth/register`, clique em **Try it out** e envie o mesmo corpo.

#### Corpo da requisição

| Campo | Obrigatório | Regra |
|---|---|---|
| `name` | Sim | Até 100 caracteres |
| `email` | Sim | E-mail válido, até 254 caracteres. Deve ser único |
| `cpf` | Sim | Exatamente 11 dígitos, apenas números (sem pontos ou traço) |
| `phone` | Sim | 10 ou 11 dígitos, apenas números (DDD + número) |
| `password` | Sim | Entre 8 e 72 caracteres |

#### Resposta esperada (200)

A senha nunca é devolvida. A `role` é a role padrão definida na entidade `UserEntity`; o cadastro não permite escolher a role.

```json
{
  "id": "3f1c2b9e-8a47-4c1e-9d55-0a6b7c2e1f10",
  "name": "Usuário Teste",
  "email": "user@test.com",
  "cpf": "12345678901",
  "phone": "83999999999",
  "role": "USER"
}
```

#### Erros do cadastro

| Situação | Status |
|---|---|
| Campo ausente, vazio ou fora das regras da tabela acima | 400 |
| E-mail já cadastrado (`E-mail já cadastrado`) | 409 |

> **Atenção ao e-mail:** o login normaliza o e-mail (remove espaços e converte para minúsculas) antes de autenticar. Cadastre sempre o e-mail em minúsculas, ou o login não encontrará o usuário.

### Opção 2: inserindo direto no banco

Útil para criar um usuário com uma role específica (por exemplo, `MANAGER`), já que o cadastro pelo endpoint usa a role padrão.

A senha precisa estar armazenada em hash BCrypt. No PostgreSQL, você pode utilizar a extensão `pgcrypto`:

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
    'Gerente Teste',
    'manager@test.com',
    '98765432100',
    '83988888888',
    crypt('senha1234', gen_salt('bf', 10)),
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

No Swagger, você pode visualizar os endpoints, consultar os contratos da API e executar requisições. Para as rotas privadas, clique em **Authorize** e informe o token JWT obtido no login.

## 9. Rotas públicas e privadas

A API é **privada por padrão**: qualquer rota que não esteja na lista de rotas públicas exige um JWT válido.

| Método | Rota | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/auth/register` | Público | Cadastra um novo usuário |
| `POST` | `/auth/login` | Público | Autentica e retorna o JWT |
| `GET` | `/auth/public-key` | Público | Chave pública (PEM) para validação dos tokens |
| `GET` | `/health` | Público | Estado da aplicação |
| `GET` | `/swagger-ui/**`, `/v3/api-docs/**` | Público | Documentação da API |
| `GET` | `/auth/me` | **Privado** | Dados do usuário dono do token |
| `*` | Demais rotas | **Privado** | Exigem `Authorization: Bearer <token>` |

### Autorização por role

O JWT carrega a claim `role` (por exemplo, `MANAGER`), que o Spring converte na authority `ROLE_MANAGER`. Para restringir uma rota por perfil, use `@PreAuthorize` no controller ou service (o `@EnableMethodSecurity` já está habilitado):

```java
@PreAuthorize("hasRole('MANAGER')")
@GetMapping("/relatorios")
public ResponseEntity<?> relatorios() { ... }
```

Usuário autenticado sem a role exigida recebe `403 Forbidden`.

## 10. Testar a autenticação

Os exemplos abaixo usam o usuário criado na [seção 6](#6-criar-um-usuário).

### Login pelo Swagger

Procure `POST /auth/login`, clique em **Try it out** e envie:

```json
{
  "email": "user@test.com",
  "password": "senha1234"
}
```

### Login pelo curl

```bash
curl -i -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"user@test.com","password":"senha1234"}'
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

### Consultar o usuário autenticado (`GET /auth/me`)

Retorna os dados do usuário dono do token, lidos diretamente das claims do JWT (sem consulta ao banco).

```bash
curl -i http://localhost:8080/auth/me \
  -H "Authorization: Bearer <accessToken>"
```

Resposta esperada (200):

```json
{
  "email": "user@test.com",
  "name": "Usuário Teste",
  "role": "USER"
}
```

O frontend pode usar esse endpoint para descobrir quem está logado, exibir os dados do usuário, liberar ou esconder telas conforme a role e verificar se o token ainda é válido.

### Respostas de erro

Todos os erros seguem o mesmo formato (`StandardError`):

```json
{
  "timestamp": 1764849600000,
  "status": 401,
  "error": "Token expired",
  "message": "Token expirado. Faça login novamente",
  "path": "/auth/me"
}
```

| Situação | Status | Campo `error` |
|---|---|---|
| E-mail mal formatado ou campos vazios/inválidos (login ou cadastro) | 400 | `Validation error` |
| E-mail já cadastrado (`POST /auth/register`) | 409 | `Conflict` |
| E-mail ou senha incorretos | 401 | `Authentication error` |
| Rota privada sem token | 401 | `Unauthorized` |
| Token malformado ou com assinatura inválida | 401 | `Invalid token` |
| Token expirado | 401 | `Token expired` |
| Autenticado, mas sem a role exigida | 403 | `Forbidden` |

Nas respostas 401 por falta ou invalidez do token, a API também envia o header `WWW-Authenticate: Bearer`.

> **Postman:** no `POST /auth/login` e no `POST /auth/register`, deixe a aba **Authorization** em **No Auth**. Um `Authorization: Bearer` herdado da collection (principalmente com token vencido) faz o Spring Security rejeitar a requisição com 401 antes de chegar ao endpoint, mesmo sendo rotas públicas.

## 11. Integração com outros microsserviços

A autenticação utiliza o algoritmo RS256, permitindo que outros serviços validem os tokens emitidos pelo Spring Boot sem compartilhar a chave privada.

O fluxo de autenticação funciona da seguinte forma:

1. O usuário se cadastra (`POST /auth/register`) e realiza login no Spring Boot.
2. O Spring Boot valida as credenciais e gera o JWT utilizando `private.pem`.
3. O token é retornado ao cliente.
4. O cliente envia o token nas requisições aos outros microsserviços.
5. Os serviços utilizam a chave pública para verificar a assinatura do JWT.

O contrato de autenticação utiliza:

| Claim | Descrição |
|---|---|
| `iss` | Emissor: `StackFlow` |
| `sub` | Identificação do usuário (e-mail) |
| `name` | Nome do usuário |
| `role` | Papel do usuário |
| `iat` | Data de emissão |
| `exp` | Data de expiração |

Os serviços consumidores devem validar a assinatura, o algoritmo RS256, o emissor e a expiração do token.

### Obtendo a chave pública

```bash
curl http://localhost:8080/auth/public-key
```

Resposta (`text/plain`):

```text
-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA...
-----END PUBLIC KEY-----
```

Apenas a chave **pública** é exposta. A chave privada nunca sai da aplicação.

### Exemplo de validação no Node.js

```js
import jwt from 'jsonwebtoken';

// Busque a chave uma vez na inicialização e reaproveite
const res = await fetch('http://localhost:8080/auth/public-key');
const publicKey = await res.text();

const payload = jwt.verify(token, publicKey, {
  algorithms: ['RS256'],
  issuer: 'StackFlow',
});
// payload.sub  -> e-mail do usuário
// payload.role -> perfil do usuário
// A expiração (exp) é validada automaticamente
```

## 12. Health Check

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

## 13. Estrutura da segurança

| Classe | Responsabilidade |
|---|---|
| `SecurityConfig` | Rotas públicas/privadas, modo stateless, validação do JWT, conversão da claim `role` em `ROLE_*` e `PasswordEncoder` (BCrypt) |
| `JwtConfig` | Carrega as chaves RSA e cria o `JwtEncoder` e o `JwtDecoder` |
| `JwtService` | Gera o token assinado com as claims do usuário |
| `AuthService` | Cadastra usuários (hash BCrypt da senha e checagem de e-mail duplicado), autentica as credenciais e emite o token |
| `SecurityExceptionDelegate` | Repassa os erros 401/403 dos filtros do Spring Security para o `GlobalExceptionHandler` |
| `GlobalExceptionHandler` | Padroniza todas as respostas de erro no formato `StandardError` |
| `AuthResource` | Endpoints `POST /auth/register`, `POST /auth/login` e `GET /auth/me` |
| `PublicKeyResource` | Endpoint `GET /auth/public-key` |

### Cadastro de usuários

| Classe | Responsabilidade |
|---|---|
| `UserRequest` | DTO de entrada do cadastro, com as validações dos campos (Bean Validation) |
| `UserResponse` | DTO de saída do cadastro, sem a senha |
| `EmailAlreadyExistsException` | Lançada quando o e-mail já está cadastrado (resulta em 409) |

O fluxo do `POST /auth/register` é: o `@Valid` valida o `UserRequest` (falha → 400), o `AuthService` verifica se o e-mail já existe (existe → `EmailAlreadyExistsException`), gera o hash BCrypt da senha, salva o `UserEntity` e devolve um `UserResponse`.

A validação do token em cada requisição é feita pelo `BearerTokenAuthenticationFilter` do Spring Security (habilitado pelo `oauth2ResourceServer`), que lê o header `Authorization`, verifica a assinatura e a expiração com o `JwtDecoder` e popula o `SecurityContext`. Não há filtro customizado.

## 14. Executar os testes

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

### O que os testes cobrem

**Autenticação (`AuthResourceTest`):**

- Login válido e validação das claims do JWT.
- E-mail com letras maiúsculas.
- Senha incorreta.
- E-mail inexistente.
- E-mail inválido.
- Corpo da requisição vazio.
- Geração e validação de tokens com RS256.

**Rotas protegidas (`ProtectedRoutesTest`):**

- `GET /auth/me` sem token retorna 401 (`Unauthorized`).
- `GET /auth/me` com token malformado retorna 401 (`Invalid token`).
- `GET /auth/me` com token assinado por outra chave retorna 401 (`Invalid token`).
- `GET /auth/me` com token expirado retorna 401 (`Token expired`).
- `GET /auth/me` com token válido retorna 200 com e-mail, nome e role.
- Rota inexistente sem token retorna 401 (a API é privada por padrão).
- `POST /auth/login` é público (corpo inválido retorna 400, e não 401).
- `GET /auth/public-key` é público e não expõe a chave privada.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `relation "users" does not exist` | Tabela não criada ou banco incorreto |
| Erro de autenticação do PostgreSQL | Usuário ou senha incorretos |
| Erro ao carregar as chaves RSA | Caminho incorreto ou arquivos inexistentes |
| Erro ao gerar o JWT | Chave privada inválida ou incompatível |
| Login retorna 401 com dados corretos | Senha não está em hash BCrypt, e-mail cadastrado com maiúsculas ou header `Authorization` indevido |
| `POST /auth/register` retorna 400 | Algum campo fora das regras: CPF com pontuação, telefone sem DDD, senha com menos de 8 caracteres, etc. Veja a lista de erros na resposta |
| `POST /auth/register` retorna 409 | O e-mail já está cadastrado |
| `POST /auth/register` retorna 401 | Header `Authorization` indevido na requisição (comum no Postman); use **No Auth** |
| `GET /auth/me` retorna 401 `Unauthorized` | Header `Authorization` ausente ou fora do formato `Bearer <token>` |
| `GET /auth/me` retorna 401 `Token expired` | Token passou do tempo definido em `JWT_EXPIRATION`; faça login novamente |
| `GET /auth/me` retorna 401 `Invalid token` | Token adulterado, malformado ou assinado com outra chave; confira se as chaves em `keys/` são as mesmas usadas para gerar o token |
| 403 em rota com `@PreAuthorize` | O usuário está autenticado, mas a role dele não é a exigida |
| `GET /auth/public-key` retorna 404 | `PublicKeyResource` ausente ou fora do pacote da aplicação (component scan) |
| Erro de conexão com o banco | PostgreSQL desligado ou `DB_URL` incorreta |
| `Could not find a valid Docker environment` | Algum teste exige Docker/Testcontainers e o Docker não está disponível |

---

Desenvolvido como projeto de estudo de desenvolvimento Back-End com Java e Spring Boot.
