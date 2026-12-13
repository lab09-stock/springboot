# StackFlow (lab09)

API REST com autenticação via JWT (access token) e refresh token com rotação, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator)
- Spring Security OAuth2 Resource Server
- PostgreSQL 17
- JWT assinado com RS256 (Nimbus)
- Refresh token opaco, com hash SHA-256 no banco, rotação a cada uso e detecção de reuso
- Flyway (previsto para gerenciamento de migrations)
- springdoc-openapi (Swagger UI)
- Maven (wrapper incluso: `mvnw`)

## Pré-requisitos

- JDK 25 ou superior
- PostgreSQL rodando em `localhost:5432`
- OpenSSL para geração das chaves RSA
- Git
- Node.js 20 ou superior (apenas para os testes de integração em Node)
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

O repositório inclui o arquivo `.env.example` com todas as variáveis necessárias. Copie-o para `.env` na raiz do projeto e ajuste os valores:

```bash
cp .env.example .env
```

No Windows PowerShell: `Copy-Item .env.example .env`.

Conteúdo do arquivo:

```properties
# PostgreSQL
DB_URL=jdbc:postgresql://localhost:5432/lab09
DB_USERNAME=postgres
DB_PASSWORD=SUA_SENHA

# JWT - RSA
JWT_PRIVATE_KEY_PATH=./keys/private.pem
JWT_PUBLIC_KEY_PATH=./keys/public.pem
JWT_EXPIRATION=3600
JWT_REFRESH_EXPIRATION=604800

# Cookies
# Dev (HTTP): COOKIE_SECURE=false. Produção (HTTPS): COOKIE_SECURE=true.
COOKIE_SECURE=false
# Strict se front e API estão no mesmo site; None se o front está em outro domínio (exige COOKIE_SECURE=true).
COOKIE_SAME_SITE=Strict

# CORS: origens do front, separadas por vírgula, sem "*".
# Produção, exemplo: https://app.exemplo.com
CORS_ALLOWED_ORIGINS=http://localhost:5173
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
| `JWT_EXPIRATION` | Validade do access token em segundos (padrão 900) |
| `JWT_REFRESH_EXPIRATION` | Validade do refresh token e do cookie em segundos (padrão 604800, 7 dias) |
| `COOKIE_SECURE` | Atributo `Secure` do cookie do refresh token. `false` só em desenvolvimento local (HTTP); `true` em produção (HTTPS) |
| `COOKIE_SAME_SITE` | Atributo `SameSite` do cookie: `Strict` (padrão), `Lax` ou `None`. `None` exige `COOKIE_SECURE=true`; a aplicação não sobe se essa combinação for inválida |
| `CORS_ALLOWED_ORIGINS` | Origens do front permitidas, separadas por vírgula. Não aceita `*`. Também é usada pela checagem de `Origin` dos endpoints que dependem de cookie |

> **Produção:** defina `COOKIE_SECURE`, `COOKIE_SAME_SITE` e `CORS_ALLOWED_ORIGINS` explicitamente. Não confie nos valores padrão de desenvolvimento.

As propriedades correspondentes em `application.properties` são `app.cookie.secure`, `app.cookie.same-site` e `app.cors.allowed-origins`.

> Nunca commite o arquivo `.env` nem credenciais reais. Mantenha-o no `.gitignore`.

## 5. Configuração do banco de dados

O Hibernate está configurado com:

```properties
spring.jpa.hibernate.ddl-auto=update
```

Essa configuração permite que o Hibernate atualize automaticamente o schema do banco de dados conforme as entidades JPA, incluindo a tabela `refresh_tokens`.

## 6. Criar um usuário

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

### Corpo da requisição

| Campo | Obrigatório | Regra |
|---|---|---|
| `name` | Sim | Até 100 caracteres |
| `email` | Sim | E-mail válido, até 254 caracteres. Deve ser único |
| `cpf` | Sim | Exatamente 11 dígitos, apenas números (sem pontos ou traço) |
| `phone` | Sim | 10 ou 11 dígitos, apenas números (DDD + número) |
| `password` | Sim | Entre 8 e 72 caracteres |

### Resposta esperada (200)

A senha nunca é devolvida. A `role` é a role padrão definida na entidade `UserEntity`; o cadastro não permite escolher a role.

```json
{
  "id": "3f1c2b9e-8a47-4c1e-9d55-0a6b7c2e1f10",
  "name": "Usuário Teste",
  "email": "user@test.com",
  "cpf": "12345678901",
  "phone": "83999999999",
  "role": "OPERATOR"
}
```

### Erros do cadastro

| Situação | Status |
|---|---|
| Campo ausente, vazio ou fora das regras da tabela acima | 400 |
| E-mail já cadastrado (`E-mail já cadastrado`) | 409 |

> **Atenção ao e-mail:** o login normaliza o e-mail (remove espaços e converte para minúsculas) antes de autenticar. Cadastre sempre o e-mail em minúsculas, ou o login não encontrará o usuário.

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

> A aplicação não sobe se `app.cors.allowed-origins` não estiver definida, se contiver `*`, ou se `COOKIE_SAME_SITE=None` for usado com `COOKIE_SECURE=false`. O `.env` é lido a partir da pasta de onde o comando é executado (a raiz do projeto).

## 8. Documentação da API

A documentação interativa está disponível pelo Swagger UI:

http://localhost:8080/swagger-ui/index.html

No Swagger, você pode visualizar os endpoints, consultar os contratos da API e executar requisições. Para as rotas privadas, clique em **Authorize** e informe o access token obtido no login.

Os endpoints `/auth/login`, `/auth/refresh` e `/auth/logout` documentam o header `Set-Cookie` das respostas. Como o Swagger UI roda na mesma origem da API, depois de fazer login por ele o navegador envia o cookie `refresh_token` automaticamente em `/auth/refresh` e `/auth/logout`. Não há campo para preencher o cookie manualmente, porque ele é `HttpOnly`.

## 9. Rotas públicas e privadas

A API é **privada por padrão**: qualquer rota que não esteja na lista de rotas públicas exige um JWT válido.

| Método | Rota | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/auth/register` | Público | Cadastra um novo usuário |
| `POST` | `/auth/login` | Público | Autentica; devolve o access token no corpo e o refresh token no cookie |
| `POST` | `/auth/refresh` | Público (exige cookie) | Rotaciona o refresh token e devolve novo access token |
| `POST` | `/auth/logout` | Público (exige cookie) | Revoga o refresh token da sessão e remove o cookie |
| `GET` | `/auth/public-key` | Público | Chave pública (PEM) para validação dos tokens |
| `GET` | `/health` | Público | Estado da aplicação |
| `GET` | `/swagger-ui/**`, `/v3/api-docs/**` | Público | Documentação da API |
| `GET` | `/auth/me` | **Privado** | Dados do usuário dono do token |
| `*` | Demais rotas | **Privado** | Exigem `Authorization: Bearer <token>` |

`/auth/refresh` e `/auth/logout` não exigem access token (ele pode já ter expirado), mas dependem do cookie `refresh_token`.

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
curl -i -c cookies.txt -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"user@test.com","password":"senha1234"}'
```

A opção `-c cookies.txt` guarda o cookie `refresh_token` para os próximos comandos.

### Resposta esperada (200)

Corpo:

```json
{
  "accessToken": "eyJhbGciOiJSUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 3600
}
```

Header (o refresh token **nunca** aparece no corpo):

```http
Set-Cookie: refresh_token=...; Path=/auth; Max-Age=604800; HttpOnly; SameSite=Strict
```

O atributo `Secure` aparece quando `COOKIE_SECURE=true`.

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

### Renovar a sessão (`POST /auth/refresh`)

Lê o refresh token do cookie, revoga o token usado e emite um novo par: novo access token no corpo e novo refresh token no cookie.

```bash
curl -i -b cookies.txt -c cookies.txt -X POST http://localhost:8080/auth/refresh
```

| Situação | Resultado |
|---|---|
| Cookie válido | 200, novo access token e novo cookie |
| Cookie ausente | 401 |
| Token inválido ou expirado | 401, cookie removido |
| Token já usado (reuso) | 401, cookie removido e **todas as sessões do usuário são revogadas** |

O reuso de um refresh token já rotacionado é tratado como possível roubo de token. Por isso, depois dele, o usuário precisa fazer login de novo.

### Encerrar a sessão (`POST /auth/logout`)

Revoga o refresh token da sessão atual e remove o cookie (`Max-Age=0`).

```bash
curl -i -b cookies.txt -c cookies.txt -X POST http://localhost:8080/auth/logout
```

- Responde sempre **204**, mesmo sem cookie, com token desconhecido ou já revogado (idempotente).
- Não exige access token válido.
- Encerra apenas a sessão atual; outras sessões do mesmo usuário (outros dispositivos) continuam ativas.
- Depois do logout, o refresh token revogado não renova mais (`/auth/refresh` responde 401).

### Cookie do refresh token

| Atributo | Valor |
|---|---|
| Nome | `refresh_token` |
| `HttpOnly` | Sempre (inacessível ao JavaScript) |
| `Path` | `/auth` (só é enviado aos endpoints de autenticação) |
| `Max-Age` | `JWT_REFRESH_EXPIRATION` |
| `Secure` | `COOKIE_SECURE` |
| `SameSite` | `COOKIE_SAME_SITE` |

Valores por ambiente:

| Ambiente | `COOKIE_SECURE` | `COOKIE_SAME_SITE` |
|---|---|---|
| Desenvolvimento local (`localhost` com portas diferentes são o mesmo *site*) | `false` | `Strict` |
| Produção, front e API no mesmo site (ex.: `app.exemplo.com` e `api.exemplo.com`) | `true` | `Strict` |
| Produção, front em domínio diferente da API | `true` | `None` |

### Uso no frontend

- Guarde o access token em memória (não em `localStorage`) e envie-o em `Authorization: Bearer`.
- Nas chamadas a `/auth/login`, `/auth/refresh` e `/auth/logout`, envie credenciais para o cookie trafegar:
    - `fetch(url, { method: 'POST', credentials: 'include' })`
    - axios: `withCredentials: true`
- Ao receber 401 em uma rota privada, chame `/auth/refresh` uma vez e repita a requisição. Se o refresh também responder 401, redirecione para o login.
- A origem do front precisa estar em `CORS_ALLOWED_ORIGINS`.

### CORS e proteção contra CSRF

- **CORS:** `CorsConfig` libera apenas as origens de `CORS_ALLOWED_ORIGINS`, com `allowCredentials(true)`. Não é aceito `*`.
- **CSRF:** o CSRF padrão do Spring está desabilitado, porque a API é stateless e o JWT vai no header `Authorization` (não é enviado automaticamente pelo navegador). Os dois endpoints que dependem de cookie (`/auth/refresh` e `/auth/logout`) são protegidos por:
    1. `SameSite` no cookie;
    2. `OriginCheckFilter`: se a requisição trouxer o header `Origin` e ele não estiver em `CORS_ALLOWED_ORIGINS` (nem for a própria origem da API), responde 403.
- Requisições sem header `Origin` (curl, servidores Node, BFF) passam, porque CSRF é um ataque feito por navegadores, que sempre enviam `Origin` em requisições `POST` entre origens.

### Respostas de erro

Todos os erros tratados pela aplicação seguem o mesmo formato (`StandardError`):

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
| Refresh token ausente, inválido, expirado ou reutilizado (`/auth/refresh`) | 401 | sem corpo; o cookie é removido |
| `Origin` não permitida em `/auth/refresh` ou `/auth/logout` | 403 | rejeitado antes de chegar ao endpoint (`Invalid CORS request` ou `Origin não permitida`) |

Nas respostas 401 por falta ou invalidez do token, a API também envia o header `WWW-Authenticate: Bearer`.

> **Postman:** no `POST /auth/login` e no `POST /auth/register`, deixe a aba **Authorization** em **No Auth**. Um `Authorization: Bearer` herdado da collection (principalmente com token vencido) faz o Spring Security rejeitar a requisição com 401 antes de chegar ao endpoint, mesmo sendo rotas públicas. O Postman guarda o cookie `refresh_token` automaticamente, então `/auth/refresh` e `/auth/logout` funcionam depois do login.

## 11. Integração com outros microsserviços

A autenticação utiliza o algoritmo RS256, permitindo que outros serviços validem os tokens emitidos pelo Spring Boot sem compartilhar a chave privada.

O fluxo de autenticação funciona da seguinte forma:

1. O usuário se cadastra (`POST /auth/register`) e realiza login no Spring Boot.
2. O Spring Boot valida as credenciais e gera o JWT utilizando `private.pem`.
3. O access token é retornado no corpo da resposta e o refresh token, no cookie `HttpOnly`.
4. O cliente envia o access token nas requisições aos outros microsserviços.
5. Os serviços utilizam a chave pública para verificar a assinatura do JWT.
6. Quando o access token expira, o cliente chama `POST /auth/refresh` no Spring Boot. **Apenas o Spring Boot conhece e valida o refresh token**; os outros serviços lidam somente com o access token.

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

### Node.js como cliente da API (SSR, BFF, scripts)

O Node não possui cookie jar nativo. Um servidor Node que fala com a API precisa guardar o `refresh_token` do `Set-Cookie` e reenviá-lo no header `Cookie` em `/auth/refresh` e `/auth/logout`. O cliente `src/test/node/auth-client.mjs` implementa isso (`login`, `refresh`, `logout`, `me` e `authedFetch`, que renova o access token sozinho ao receber 401) e serve de exemplo. Requisições de servidor sem header `Origin` são aceitas pela API.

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
| `SecurityConfig` | Rotas públicas/privadas, modo stateless, CORS, `OriginCheckFilter`, validação do JWT, conversão da claim `role` em `ROLE_*` e `PasswordEncoder` (BCrypt) |
| `CorsConfig` | Origens permitidas (`CORS_ALLOWED_ORIGINS`) com credenciais; recusa `*` |
| `OriginCheckFilter` | Rejeita (403) `Origin` não permitida em `POST /auth/refresh` e `POST /auth/logout` |
| `JwtConfig` | Carrega as chaves RSA e cria o `JwtEncoder` e o `JwtDecoder` |
| `JwtService` | Gera o access token assinado com as claims do usuário |
| `AuthService` | Cadastra usuários, autentica as credenciais, emite o access token, rotaciona o refresh token e encerra a sessão (`logout`) |
| `RefreshTokenService` | Cria, rotaciona e revoga refresh tokens; detecta reuso e revoga todas as sessões do usuário |
| `RefreshCookieFactory` | Monta o cookie `refresh_token` (e o cookie de remoção) com `HttpOnly`, `Secure` e `SameSite` configuráveis; valida a configuração na subida |
| `RefreshTokenEntity` / `RefreshTokenRepository` | Persistência dos refresh tokens (guarda apenas o hash SHA-256, nunca o token) |
| `SecurityExceptionDelegate` | Repassa os erros 401/403 dos filtros do Spring Security para o `GlobalExceptionHandler` |
| `GlobalExceptionHandler` | Padroniza as respostas de erro no formato `StandardError` |
| `AuthResource` | Endpoints `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` e `GET /auth/me` |
| `PublicKeyResource` | Endpoint `GET /auth/public-key` |

### Refresh token

- O refresh token é um valor aleatório de 256 bits, opaco (não é JWT). O banco guarda só o hash SHA-256.
- A cada `/auth/refresh`, o token usado é revogado e um novo é emitido (rotação). A busca usa lock pessimista, para que duas requisições simultâneas com o mesmo token não gerem dois tokens válidos.
- Se um token já revogado for apresentado de novo, todos os refresh tokens ativos do usuário são revogados.
- No logout, apenas o token da sessão atual é revogado.

### Cadastro de usuários

| Classe | Responsabilidade |
|---|---|
| `UserRequest` | DTO de entrada do cadastro, com as validações dos campos (Bean Validation) |
| `UserResponse` | DTO de saída do cadastro, sem a senha |
| `EmailAlreadyExistsException` | Lançada quando o e-mail já está cadastrado (resulta em 409) |

O fluxo do `POST /auth/register` é: o `@Valid` valida o `UserRequest` (falha → 400), o `AuthService` verifica se o e-mail já existe (existe → `EmailAlreadyExistsException`), gera o hash BCrypt da senha, salva o `UserEntity` e devolve um `UserResponse`.

A validação do access token em cada requisição é feita pelo `BearerTokenAuthenticationFilter` do Spring Security (habilitado pelo `oauth2ResourceServer`), que lê o header `Authorization`, verifica a assinatura e a expiração com o `JwtDecoder` e popula o `SecurityContext`. O único filtro customizado é o `OriginCheckFilter`, restrito aos endpoints de cookie.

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
security.jwt.refresh-expiration=604800

app.cookie.secure=false
app.cookie.same-site=Strict
app.cors.allowed-origins=http://localhost:5173
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`.
- Hibernate `create-drop`, que cria as tabelas ao iniciar o contexto e as remove ao encerrá-lo.
- Flyway desabilitado.
- Chaves RSA configuradas pelas variáveis de ambiente.
- Cookie sem `Secure` e com `SameSite=Strict`, e a origem do front liberada no CORS. A origem em `app.cors.allowed-origins` deve ser a mesma usada nos testes (`ALLOWED_ORIGIN` em `AuthSessionIntegrationTest`).

### Executar os testes Java

```bash
./mvnw test
```

No Windows PowerShell:

```powershell
.\mvnw.cmd test
```

Ou, no IntelliJ, execute as classes de teste do projeto.

### O que os testes Java cobrem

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

**Sessão, cookie, CORS e CSRF (`AuthSessionIntegrationTest`):**

- Atributos do cookie no login (`HttpOnly`, `Path=/auth`, `SameSite`).
- Logout: 204, cookie removido, token revogado, idempotência e encerramento apenas da sessão atual.
- Refresh: rotação do token e reuso derrubando todas as sessões.
- `Origin` não permitida bloqueada (403) em `/auth/refresh` e `/auth/logout`, sem consumir o token.
- Preflight de CORS liberando credenciais apenas para a origem configurada.

**Cookie (`RefreshCookieFactoryTest`):** teste unitário dos atributos do cookie, do cookie de remoção e das validações de configuração (`SameSite=None` sem `Secure`, valor inválido).

### Testes de integração em Node.js

Rodam contra a API **já em execução** e validam o fluxo de sessão do ponto de vista de um cliente HTTP externo. Ficam em `src/test/node` e não são executados pelo Maven.

Arquivos:

- `auth-client.mjs`: cliente com cookie jar manual (`login`, `refresh`, `logout`, `me`, `authedFetch`).
- `auth-flow.test.mjs`: 13 testes com o runner nativo do Node (`node --test`), sem dependências.

Pré-requisitos: Node.js 20 ou superior, API no ar (`./mvnw spring-boot:run`) e a origem usada nos testes presente em `CORS_ALLOWED_ORIGINS`.

No Linux, macOS ou Git Bash:

```bash
cd src/test/node
BASE_URL=http://localhost:8080 ORIGIN=http://localhost:5173 node --test auth-flow.test.mjs
```

No Windows PowerShell:

```powershell
cd src\test\node
$env:BASE_URL = "http://localhost:8080"
$env:ORIGIN = "http://localhost:5173"
node --test auth-flow.test.mjs
```

Variáveis:

| Variável | Descrição |
|---|---|
| `BASE_URL` | URL da API (padrão `http://localhost:8080`) |
| `ORIGIN` | Origem do front; deve estar em `CORS_ALLOWED_ORIGINS` (padrão do script `http://localhost:3000`, então informe a origem do seu front) |
| `EMAIL` e `PASSWORD` | Usuário existente. Se omitidas, o teste cadastra um usuário novo a cada execução |
| `EXPECT_SECURE=true` | Exige o atributo `Secure` no cookie (use em homologação e produção) |
| `EXPECT_SAMESITE` | Exige um valor de `SameSite` (`Strict`, `Lax` ou `None`) |

O que os testes Node cobrem:

- Login: access token no corpo, refresh token somente no cookie, atributos do cookie.
- `/auth/me` com e sem access token.
- Rotação do refresh token e reuso derrubando todas as sessões (com cookie removido no 401).
- Logout: 204, cookie removido, token deixa de renovar, idempotência, sessão atual apenas e funcionamento sem access token.
- `Origin` não permitida bloqueada com 403 e token não consumido.
- Chamada de servidor sem header `Origin` aceita.
- Preflight de CORS liberando credenciais só para a origem configurada.
- `authedFetch` renovando o access token sozinho ao receber 401.

Para validar `Secure` e `SameSite` em outro ambiente:

```powershell
$env:BASE_URL = "https://api.seudominio.com"
$env:ORIGIN = "https://app.seudominio.com"
$env:EXPECT_SECURE = "true"
node --test auth-flow.test.mjs
```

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
| `GET /auth/me` retorna 401 `Token expired` | Access token passou do tempo definido em `JWT_EXPIRATION`; chame `/auth/refresh` ou faça login novamente |
| `GET /auth/me` retorna 401 `Invalid token` | Token adulterado, malformado ou assinado com outra chave; confira se as chaves em `keys/` são as mesmas usadas para gerar o token |
| `/auth/refresh` retorna 401 | Cookie ausente, token expirado, token já usado (reuso revoga todas as sessões) ou logout já feito. Faça login novamente |
| `/auth/refresh` não envia o cookie pelo navegador | Faltou `credentials: 'include'` (fetch) ou `withCredentials: true` (axios), a origem do front não está em `CORS_ALLOWED_ORIGINS`, ou `Secure` está ativo em uma página HTTP |
| Cookie não é enviado entre front e API em domínios diferentes | Use `COOKIE_SAME_SITE=None` com `COOKIE_SECURE=true` (HTTPS) |
| `403 Invalid CORS request` | A `Origin` da requisição não está em `CORS_ALLOWED_ORIGINS`. Confira o valor exato (sem barra no final) e reinicie a API depois de mudar o `.env` |
| A aplicação não sobe: `app.cors.allowed-origins` | `CORS_ALLOWED_ORIGINS` não definida ou contendo `*` |
| A aplicação não sobe: `SameSite=None exige app.cookie.secure=true` | `COOKIE_SAME_SITE=None` combinado com `COOKIE_SECURE=false` |
| Testes Node com `ECONNREFUSED` | A API não está rodando, ou está em outra porta (ajuste `BASE_URL`) |
| `BASE_URL=... node ...` não reconhecido no PowerShell | Essa sintaxe só funciona em Linux, macOS e Git Bash. No PowerShell use `$env:BASE_URL = "..."` |
| 403 em rota com `@PreAuthorize` | O usuário está autenticado, mas a role dele não é a exigida |
| `GET /auth/public-key` retorna 404 | `PublicKeyResource` ausente ou fora do pacote da aplicação (component scan) |
| Erro de conexão com o banco | PostgreSQL desligado ou `DB_URL` incorreta |
| `Could not find a valid Docker environment` | Algum teste exige Docker/Testcontainers e o Docker não está disponível |

---

Desenvolvido como projeto de estudo de desenvolvimento Back-End com Java e Spring Boot.