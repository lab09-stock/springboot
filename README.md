# StackFlow (lab09)

API REST com autenticação via JWT, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL. Inclui refresh tokens com rotação, atualização de perfil e troca de senha com confirmação por código enviado por e-mail.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator, Mail)
- Spring Security OAuth2 Resource Server
- PostgreSQL 17
- JWT assinado com RS256 (Nimbus)
- Refresh tokens opacos, guardados com hash SHA-256 e enviados em cookie
- Envio de e-mail via SMTP (Gmail em desenvolvimento)
- Flyway (previsto para gerenciamento de migrations; atualmente desabilitado)
- springdoc-openapi (Swagger UI)
- Maven (wrapper incluso: `mvnw`)

## Pré-requisitos

- JDK 25 ou superior
- PostgreSQL rodando em `localhost:5432`
- OpenSSL para geração das chaves RSA
- Uma conta de e-mail com SMTP para o envio dos códigos (veja a [seção 5](#5-configurar-o-envio-de-e-mail))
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
├── .env.example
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

- **Pelo endpoint da API (recomendado):** `GET /auth/public-key` devolve a chave em formato PEM. Veja a seção [Integração com outros microsserviços](#13-integração-com-outros-microsserviços).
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

# Mail - SMTP Gmail
MAIL_USERNAME=seuemail@gmail.com
MAIL_PASSWORD=SENHA_DE_APP_DO_GMAIL
MAIL_FROM=seuemail@gmail.com

# Cookies
COOKIE_SECURE=false

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:3000
```

O arquivo `application.properties` importa automaticamente o `.env`, caso ele exista:

```properties
spring.config.import=optional:file:.env[.properties]
```

As variáveis utilizadas pela aplicação são:

| Variável | Obrigatória | Padrão | Descrição |
|---|---|---|---|
| `DB_URL` | Sim | - | URL de conexão com o PostgreSQL |
| `DB_USERNAME` | Sim | - | Usuário do banco |
| `DB_PASSWORD` | Sim | - | Senha do banco |
| `JWT_PRIVATE_KEY_PATH` | Sim | - | Caminho da chave privada RSA |
| `JWT_PUBLIC_KEY_PATH` | Sim | - | Caminho da chave pública RSA |
| `JWT_EXPIRATION` | Não | `900` | Validade do access token, em segundos |
| `JWT_REFRESH_EXPIRATION` | Não | `604800` | Validade do refresh token, em segundos (7 dias) |
| `MAIL_USERNAME` | Sim | - | Usuário do SMTP (e-mail da conta remetente) |
| `MAIL_PASSWORD` | Sim | - | Senha do SMTP (no Gmail, uma **senha de app**) |
| `MAIL_FROM` | Não | `MAIL_USERNAME` | Endereço exibido como remetente |
| `COOKIE_SECURE` | Não | `true` | Marca o cookie do refresh token como `Secure`. Use `false` apenas em desenvolvimento local (HTTP) |
| `CORS_ALLOWED_ORIGINS` | Não | `http://localhost:3000` | Origens permitidas pelo CORS (separadas por vírgula) |

> `COOKIE_SECURE` tem padrão `true`. Em `http://localhost` o navegador não envia cookies `Secure`, então no `.env` de desenvolvimento ele deve ser `false`. Em produção, mantenha `true` e use HTTPS.

> Nunca commite o arquivo `.env` nem credenciais reais. Mantenha-o no `.gitignore`. Se uma senha de app ou senha de banco for exposta, revogue e gere outra.

## 5. Configurar o envio de e-mail

A troca de senha envia um código de 6 dígitos para o e-mail do usuário. A aplicação usa SMTP, configurado em `application.properties`:

```properties
spring.mail.host=smtp.gmail.com
spring.mail.port=587
spring.mail.username=${MAIL_USERNAME}
spring.mail.password=${MAIL_PASSWORD}
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
spring.mail.properties.mail.smtp.starttls.required=true

app.mail.from=${MAIL_FROM:${MAIL_USERNAME}}
```

### Gmail

A senha normal da conta **não funciona** no SMTP. É preciso:

1. Ativar a **verificação em duas etapas** na conta Google.
2. Em *Conta Google → Segurança → Senhas de app*, gerar uma senha de app.
3. Colocar a senha de 16 caracteres em `MAIL_PASSWORD`, **sem espaços**.
4. Manter `MAIL_FROM` igual a `MAIL_USERNAME`, pois o Gmail reescreve ou rejeita outros remetentes.

### Desenvolvimento sem conta real (opcional)

Para testar sem enviar e-mails de verdade, rode o MailHog:

```bash
docker run -p 1025:1025 -p 8025:8025 mailhog/mailhog
```

E sobrescreva as propriedades no `.env` (o `.env` é carregado como arquivo `.properties` e tem precedência sobre o `application.properties`):

```properties
spring.mail.host=localhost
spring.mail.port=1025
spring.mail.properties.mail.smtp.auth=false
spring.mail.properties.mail.smtp.starttls.enable=false
spring.mail.properties.mail.smtp.starttls.required=false
```

Os e-mails ficam visíveis em `http://localhost:8025`.

### Erro `PKIX path building failed`

Se o envio falhar com `Could not convert socket to TLS` e `PKIX path building failed`, o Java não confia no certificado apresentado pelo servidor SMTP. A causa mais comum é um **antivírus com varredura de e-mail/SSL** (Avast, Kaspersky, ESET, Bitdefender) ou um proxy de rede corporativa ou de faculdade. Soluções:

- Desativar a varredura de e-mail/SSL do antivírus, ou excluir o `java.exe` dela.
- Importar o certificado raiz no truststore do Java:

  ```bash
  keytool -importcert -alias smtp-ca -file certificado.crt \
    -keystore "$JAVA_HOME/lib/security/cacerts" -storepass changeit
  ```

- Somente em desenvolvimento, confiar no host sem validar o certificado (desativa a proteção contra interceptação, **nunca use em produção**):

  ```properties
  spring.mail.properties.mail.smtp.ssl.trust=smtp.gmail.com
  ```

## 6. Configuração do banco de dados

O Hibernate está configurado com:

```properties
spring.jpa.hibernate.ddl-auto=update
```

Essa configuração permite que o Hibernate crie e atualize automaticamente o schema conforme as entidades JPA, incluindo as tabelas `refresh_tokens` e `password_change_codes`. O Flyway está desabilitado (`spring.flyway.enabled=false`).

> `ddl-auto=update` é cômodo em desenvolvimento, mas não é recomendado em produção. Nesse caso, habilite o Flyway e versione o schema em migrations.

## 7. Criar um usuário

Com a aplicação em execução (veja a [seção 8](#8-executar-a-aplicação)), utilize `POST /auth/register`. A rota é pública e a senha é armazenada com hash BCrypt automaticamente.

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

> **Atenção ao e-mail:** o login normaliza o e-mail (remove espaços e converte para minúsculas) antes de autenticar. Cadastre sempre o e-mail em minúsculas, ou o login não encontrará o usuário. O `PATCH /users/me` já normaliza o e-mail para minúsculas automaticamente.

## 8. Executar a aplicação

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

## 9. Documentação da API

A documentação interativa está disponível pelo Swagger UI:

http://localhost:8080/swagger-ui/index.html

No Swagger, você pode visualizar os endpoints, consultar os contratos da API e executar requisições. Para as rotas privadas, clique em **Authorize** e informe o token JWT obtido no login.

## 10. Rotas públicas e privadas

A API é **privada por padrão**: qualquer rota que não esteja na lista de rotas públicas exige um JWT válido.

| Método | Rota | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/auth/register` | Público | Cadastra um novo usuário |
| `POST` | `/auth/login` | Público | Autentica e retorna o JWT (e o refresh token em cookie) |
| `GET` | `/auth/public-key` | Público | Chave pública (PEM) para validação dos tokens |
| `GET` | `/health` | Público | Estado da aplicação |
| `GET` | `/swagger-ui/**`, `/v3/api-docs/**` | Público | Documentação da API |
| `GET` | `/auth/me` | **Privado** | Dados do usuário dono do token |
| `GET` | `/users` | **Privado** | Lista usuários (sem `size`, lista tudo; com `size` e `page`, pagina) |
| `GET` | `/users/{id}` | **Privado** | `MANAGER` ou o próprio usuário |
| `PATCH` | `/users/me` | **Privado** | Atualiza nome e/ou e-mail do usuário logado |
| `POST` | `/users/me/password/code` | **Privado** | Passo 1 da troca de senha: envia o código por e-mail |
| `PATCH` | `/users/me/password` | **Privado** | Passo 2 da troca de senha: confirma o código |
| `*` | Demais rotas | **Privado** | Exigem `Authorization: Bearer <token>` |

### Autorização por role

O JWT carrega a claim `role` (por exemplo, `MANAGER`), que o Spring converte na authority `ROLE_MANAGER`. Para restringir uma rota por perfil, use `@PreAuthorize` no controller ou service (o `@EnableMethodSecurity` já está habilitado):

```java
@PreAuthorize("hasRole('MANAGER')")
@GetMapping("/relatorios")
public ResponseEntity<?> relatorios() { ... }
```

Usuário autenticado sem a role exigida recebe `403 Forbidden`.

## 11. Testar a autenticação

Os exemplos abaixo usam o usuário criado na [seção 7](#7-criar-um-usuário).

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
  "expiresInSeconds": 900
}
```

O `expiresInSeconds` reflete o valor de `JWT_EXPIRATION` (padrão `900`, ou `3600` se você usar o `.env.example`). Além do access token, o login envia o **refresh token** no header `Set-Cookie`. Veja a seção [Refresh tokens](#refresh-tokens).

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

> Como esses dados vêm das claims, após trocar nome ou e-mail em `PATCH /users/me` o access token atual continua com os valores antigos até expirar ou ser renovado.

### Refresh tokens

- O refresh token é um valor aleatório de 256 bits, entregue ao cliente em **cookie** (`Set-Cookie`). No banco, só é guardado o **hash SHA-256**, nunca o valor original.
- Sua validade é definida por `JWT_REFRESH_EXPIRATION` (padrão 7 dias).
- A cada renovação o token é **rotacionado**: o atual é revogado e um novo é emitido.
- Se um token **já revogado** for reutilizado, a API entende como possível roubo e **revoga todas as sessões** do usuário.
- A troca de senha também revoga todos os refresh tokens do usuário e limpa o cookie. Depois dela, é necessário fazer login novamente. O access token continua válido até expirar.
- Com `COOKIE_SECURE=true`, o cookie só é enviado por HTTPS. Em desenvolvimento local, use `COOKIE_SECURE=false`.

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
| E-mail já cadastrado (`POST /auth/register` ou `PATCH /users/me`) | 409 | `Conflict` |
| E-mail ou senha incorretos | 401 | `Authentication error` |
| Rota privada sem token | 401 | `Unauthorized` |
| Token malformado ou com assinatura inválida | 401 | `Invalid token` |
| Token expirado | 401 | `Token expired` |
| Autenticado, mas sem a role exigida | 403 | `Forbidden` |
| Código de troca de senha inválido, expirado ou com tentativas esgotadas | 400 | - |
| Novo código pedido antes de 60 segundos | 429 | - |
| Falha ao enviar o e-mail (SMTP indisponível ou mal configurado) | 503 | - |

> Os erros 400 (código inválido), 429 e 503 da troca de senha são lançados com `@ResponseStatus`/`ResponseStatusException`. Se o `GlobalExceptionHandler` não tratar essas exceções, a resposta sai no formato padrão do Spring em vez do `StandardError`.

> **Postman:** no `POST /auth/login` e no `POST /auth/register`, deixe a aba **Authorization** em **No Auth**. Um `Authorization: Bearer` herdado da collection (principalmente com token vencido) faz o Spring Security rejeitar a requisição com 401 antes de chegar ao endpoint, mesmo sendo rotas públicas.

## 12. Perfil e troca de senha

Todas as rotas desta seção exigem `Authorization: Bearer <accessToken>` e operam sobre o usuário dono do token (claim `uid`).

### Atualizar nome e e-mail (`PATCH /users/me`)

Atualização parcial: campo ausente ou `null` não é alterado.

```bash
curl -i -X PATCH http://localhost:8080/users/me \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Novo Nome","email":"novo@test.com"}'
```

| Campo | Regra |
|---|---|
| `name` | Opcional. 1 a 100 caracteres (espaços nas pontas são removidos) |
| `email` | Opcional. E-mail válido, 1 a 254 caracteres. É convertido para minúsculas e deve ser único |

Respostas: `200` com o usuário atualizado, `400` para dados inválidos e `409` se o e-mail já pertence a outro usuário. Enviar o próprio e-mail atual é permitido.

### Trocar a senha (2 etapas)

A troca exige confirmação por código enviado ao e-mail cadastrado.

**Etapa 1: pedir o código** (`POST /users/me/password/code`)

```bash
curl -i -X POST http://localhost:8080/users/me/password/code \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"newPassword":"novaSenha123","confirmNewPassword":"novaSenha123"}'
```

| Campo | Regra |
|---|---|
| `newPassword` | Obrigatório. Mínimo de 8 caracteres e no máximo 72 **bytes** (limite do BCrypt) |
| `confirmNewPassword` | Obrigatório. Deve ser igual a `newPassword` |

Se estiver tudo certo, a API responde `204`, gera um código de 6 dígitos e o envia por e-mail. A nova senha já fica guardada com hash BCrypt, aguardando a confirmação.

**Etapa 2: confirmar o código** (`PATCH /users/me/password`)

```bash
curl -i -X PATCH http://localhost:8080/users/me/password \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"code":"123456"}'
```

Se o código estiver correto, a senha é alterada, **todos os refresh tokens são revogados**, o cookie de refresh é limpo e a API responde `204`.

Regras do código:

| Regra | Valor |
|---|---|
| Validade | 10 minutos |
| Tentativas erradas | No máximo 5; depois disso o pedido é descartado e é preciso pedir outro código |
| Reenvio | Um novo código só pode ser pedido após 60 segundos (senão `429`) |
| Novo pedido | Substitui o código anterior |
| Armazenamento | O código e a nova senha ficam com hash; nada é guardado em texto puro |

Erros: `400` (campos inválidos, senhas diferentes, código inválido/expirado), `429` (reenvio antes de 60 s) e `503` (falha no envio do e-mail; nada fica pendente).

## 13. Integração com outros microsserviços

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
| `uid` | ID do usuário (UUID). Prefira esta claim para identificar o usuário, pois o e-mail pode mudar |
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
// payload.uid  -> ID do usuário (use para identificar; o e-mail pode mudar)
// payload.sub  -> e-mail do usuário no momento do login
// payload.role -> perfil do usuário
// A expiração (exp) é validada automaticamente
```

## 14. Health Check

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

## 15. Estrutura da segurança

| Classe | Responsabilidade |
|---|---|
| `SecurityConfig` | Rotas públicas/privadas, modo stateless, validação do JWT, conversão da claim `role` em `ROLE_*` e `PasswordEncoder` (BCrypt) |
| `JwtConfig` | Carrega as chaves RSA e cria o `JwtEncoder` e o `JwtDecoder` |
| `JwtService` | Gera o token assinado com as claims do usuário |
| `RefreshTokenService` | Cria, rotaciona e revoga refresh tokens (com hash SHA-256, lock pessimista e detecção de reuso) |
| `RefreshCookieFactory` | Monta e limpa o cookie do refresh token |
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

### Perfil e troca de senha

| Classe | Responsabilidade |
|---|---|
| `UserResource` | Endpoints `GET /users`, `GET /users/{id}`, `PATCH /users/me`, `POST /users/me/password/code` e `PATCH /users/me/password` |
| `UserService` | Consulta usuários e atualiza nome/e-mail, validando duplicidade (inclusive em concorrência, via constraint única) |
| `PasswordChangeService` | Gera o código, guarda o pedido pendente, valida o código (validade, tentativas e reenvio) e aplica a nova senha |
| `PasswordChangeCodeEntity` / `PasswordChangeCodeRepository` | Pedido pendente de troca de senha, um por usuário, com hash do código e da nova senha |
| `MailService` | Envia o e-mail com o código via `JavaMailSender` |
| `RefreshTokenRevoker` | Interface usada pelo `PasswordChangeService` para revogar os refresh tokens, implementada pelo `RefreshTokenService` |
| `UpdateProfileRequest` | DTO do `PATCH /users/me` |
| `RequestPasswordChangeRequest` / `ConfirmPasswordChangeRequest` | DTOs das etapas 1 e 2 da troca de senha |
| `InvalidVerificationCodeException` | Código inválido, expirado ou com tentativas esgotadas (400) |

A validação do token em cada requisição é feita pelo `BearerTokenAuthenticationFilter` do Spring Security (habilitado pelo `oauth2ResourceServer`), que lê o header `Authorization`, verifica a assinatura e a expiração com o `JwtDecoder` e popula o `SecurityContext`. Não há filtro customizado.

## 16. Executar os testes

### Configurar o perfil de teste

O perfil de teste deve utilizar o banco separado `lab09_test` e as mesmas chaves RSA configuradas para a aplicação.

Configuração atual em `application-test.properties`:

```properties
spring.config.import=optional:file:.env[.properties]

# Banco de teste
spring.datasource.url=jdbc:postgresql://localhost:5432/lab09_test
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=org.postgresql.Driver

spring.jpa.hibernate.ddl-auto=create-drop
spring.flyway.enabled=false

# JWT - RS256
security.jwt.private-key=file:${JWT_PRIVATE_KEY_PATH}
security.jwt.public-key=file:${JWT_PUBLIC_KEY_PATH}
security.jwt.expiration=3600
security.jwt.refresh-expiration=604800

# Cookies
app.cookie.secure=false

# Mail - ambiente de teste
spring.mail.host=localhost
spring.mail.port=1025
spring.mail.properties.mail.smtp.auth=false
spring.mail.properties.mail.smtp.starttls.enable=false

app.mail.from=no-reply@stackflow.test
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`.
- Hibernate `create-drop`, que cria as tabelas ao iniciar o contexto e as remove ao encerrá-lo.
- Flyway desabilitado.
- Chaves RSA configuradas pelas variáveis de ambiente.
- Cookie sem `Secure`, para funcionar em HTTP.
- SMTP apontando para `localhost:1025`, **sem usar o Gmail**. Testes que disparam e-mail (como o pedido de código de troca de senha) devem mockar o `JavaMailSender` (`@MockitoBean`) ou ter um servidor SMTP de teste, como o MailHog, rodando nessa porta. Caso contrário, o envio falha com 503.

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
| `Could not resolve placeholder 'MAIL_USERNAME'` | Variáveis de e-mail ausentes no `.env` |
| Login retorna 401 com dados corretos | Senha não está em hash BCrypt, e-mail cadastrado com maiúsculas ou header `Authorization` indevido |
| `POST /auth/register` retorna 400 | Algum campo fora das regras: CPF com pontuação, telefone sem DDD, senha com menos de 8 caracteres, etc. Veja a lista de erros na resposta |
| `POST /auth/register` retorna 409 | O e-mail já está cadastrado |
| `POST /auth/register` retorna 401 | Header `Authorization` indevido na requisição (comum no Postman); use **No Auth** |
| `GET /auth/me` retorna 401 `Unauthorized` | Header `Authorization` ausente ou fora do formato `Bearer <token>` |
| `GET /auth/me` retorna 401 `Token expired` | Token passou do tempo definido em `JWT_EXPIRATION`; faça login novamente |
| `GET /auth/me` retorna 401 `Invalid token` | Token adulterado, malformado ou assinado com outra chave; confira se as chaves em `keys/` são as mesmas usadas para gerar o token |
| 403 em rota com `@PreAuthorize` | O usuário está autenticado, mas a role dele não é a exigida |
| `GET /auth/public-key` retorna 404 | `PublicKeyResource` ausente ou fora do pacote da aplicação (component scan) |
| Cookie do refresh token não é enviado pelo navegador | `COOKIE_SECURE=true` em ambiente HTTP; use `false` em desenvolvimento local |
| `POST /users/me/password/code` retorna 503 | Falha no envio do e-mail. Veja o log da aplicação para a causa e a [seção 5](#5-configurar-o-envio-de-e-mail) |
| Log com `AuthenticationFailedException` / `535` | `MAIL_USERNAME` ou `MAIL_PASSWORD` incorretos; no Gmail, use uma senha de app sem espaços |
| Log com `PKIX path building failed` | Antivírus ou proxy interceptando o TLS do SMTP. Veja a [seção 5](#erro-pkix-path-building-failed) |
| `POST /users/me/password/code` retorna 429 | Novo código pedido antes de 60 segundos |
| `PATCH /users/me/password` retorna 400 | Código errado, expirado ou com mais de 5 tentativas; peça um novo código |
| Erro de conexão com o banco | PostgreSQL desligado ou `DB_URL` incorreta |
| `Could not find a valid Docker environment` | Algum teste exige Docker/Testcontainers e o Docker não está disponível |

---

Desenvolvido como projeto de estudo de desenvolvimento Back-End com Java e Spring Boot.