# StackFlow

API REST com autenticação via JWT, construída com Spring Boot 4, Spring Security (OAuth2 Resource Server), JPA/Hibernate e PostgreSQL. Inclui refresh tokens com rotação, atualização de perfil e troca de senha com confirmação por código enviado por e-mail.

## Tecnologias

- Java 25
- Spring Boot 4.2.0 (Web MVC, Data JPA, Security, Validation, Actuator, Mail)
- Spring Security OAuth2 Resource Server
- JWT assinado com RS256 (Nimbus)
- Refresh tokens opacos, armazenados com hash SHA-256, com rotação e detecção de reuso
- BCrypt para hash de senhas
- Envio de e-mail via SMTP (Gmail em desenvolvimento)
- PostgreSQL 17
- Maven Wrapper
- Springdoc OpenAPI / Swagger UI
- Node.js para testes de integração HTTP
- [Jenkins para integração contínua](#integração-contínua-com-jenkins)
- Flyway (previsto para gerenciamento de migrations; atualmente desabilitado)

> O Flyway está desabilitado no momento. O gerenciamento do schema é feito pelo Hibernate.

## Funcionalidades

- Cadastro e autenticação de usuários.
- Autorização baseada em roles.
- Geração e validação de JWT com RS256.
- Refresh tokens armazenados no banco somente como hash SHA-256.
- Rotação automática de refresh tokens.
- Detecção de reutilização de tokens e revogação das sessões.
- Logout com revogação da sessão atual.
- Atualização de perfil (nome e e-mail).
- Troca de senha com confirmação por código enviado ao e-mail, revogando todas as sessões ao final.
- Cookies HttpOnly com configuração de Secure e SameSite.
- Proteção de endpoints com CORS e validação de Origin.
- Limpeza agendada de refresh tokens expirados.
- Documentação interativa com Swagger.
- Testes automatizados com Java e Node.js.

## Pré-requisitos

- JDK 25 ou superior.
- PostgreSQL 17.
- OpenSSL para geração das chaves RSA.
- Node.js 20 ou superior (para os testes de integração).
- Conta de e-mail com SMTP configurado (para o envio dos códigos).
- Git.
- (Opcional) Postman ou Swagger para testar a API.

O Maven não precisa ser instalado, pois o projeto inclui o Maven Wrapper.

## Configuração

### 1. Clonar o repositório

```bash
git clone <url-do-repositorio>
cd lab09
```

### 2. Criar os bancos de dados

Crie os bancos principal e de testes no PostgreSQL:

```sql
CREATE DATABASE lab09;
CREATE DATABASE lab09_test;
```

O banco `lab09_test` é utilizado pelos testes automatizados, mantendo os dados de desenvolvimento separados.

### 3. Gerar as chaves RSA

A aplicação utiliza RS256, que trabalha com duas chaves:

- **Chave privada:** utilizada para assinar os JWTs. Deve permanecer secreta.
- **Chave pública:** utilizada para validar a assinatura dos JWTs por outros serviços.

Crie a pasta e gere as chaves:

```bash
mkdir keys

openssl genpkey -algorithm RSA \
  -out keys/private.pem \
  -pkeyopt rsa_keygen_bits:2048

openssl pkey -in keys/private.pem \
  -pubout \
  -out keys/public.pem
```

Estrutura esperada:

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

**Importante:** não versione a pasta `keys/` nem o arquivo `.env`. As chaves devem ser geradas localmente ou configuradas de forma segura no ambiente de implantação.

Outros serviços podem obter a chave pública pelo endpoint `GET /auth/public-key` (veja [Integração com outros microsserviços](#integração-com-outros-microsserviços)) ou copiando `keys/public.pem`.

### 4. Configurar as variáveis de ambiente

Copie o arquivo de exemplo:

```bash
cp .env.example .env
```

No Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Configure os valores:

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

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:3000

# Cookies
COOKIE_SECURE=false
COOKIE_SAME_SITE=Strict
```

O `application.properties` importa automaticamente o arquivo `.env`, caso exista:

```properties
spring.config.import=optional:file:.env[.properties]
```

#### Variáveis disponíveis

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
| `MAIL_PASSWORD` | Sim | - | Senha do SMTP (no Gmail, uma senha de app) |
| `MAIL_FROM` | Não | `MAIL_USERNAME` | Endereço exibido como remetente |
| `COOKIE_SECURE` | Não | `true` | Define o atributo Secure do cookie |
| `COOKIE_SAME_SITE` | Não | Conforme configuração da aplicação | Define o atributo SameSite: `Strict`, `Lax` ou `None` |
| `CORS_ALLOWED_ORIGINS` | Não | `http://localhost:3000` | Origens permitidas pelo CORS, separadas por vírgula |

**Configuração dos cookies e do CORS:**

- Desenvolvimento HTTP: `COOKIE_SECURE=false`.
- Produção HTTPS: `COOKIE_SECURE=true`.
- `SameSite=None` exige `COOKIE_SECURE=true`.
- Não utilize `*` em `CORS_ALLOWED_ORIGINS`.
- Em produção, configure explicitamente todas as variáveis.

> Nunca commite o arquivo `.env` nem credenciais reais. Mantenha-o no `.gitignore`. Se uma senha de app ou senha de banco for exposta, revogue e gere outra.

### 5. Configurar o envio de e-mail

A troca de senha envia um código de 6 dígitos para o e-mail do usuário. A aplicação utiliza SMTP, configurado em `application.properties`:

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

#### Gmail

A senha normal da conta não funciona no SMTP. É necessário:

1. Ativar a verificação em duas etapas na conta Google.
2. Em Conta Google → Segurança → Senhas de app, gerar uma senha de app.
3. Colocar a senha de 16 caracteres em `MAIL_PASSWORD`, sem espaços.
4. Manter `MAIL_FROM` igual a `MAIL_USERNAME`.

#### Desenvolvimento sem conta real (opcional)

Para testar sem enviar e-mails de verdade, é possível utilizar o MailHog:

```bash
docker run -p 1025:1025 -p 8025:8025 mailhog/mailhog
```

Sobrescreva as propriedades SMTP no `.env` (ele é carregado como arquivo `.properties` e tem precedência sobre o `application.properties`):

```properties
spring.mail.host=localhost
spring.mail.port=1025
spring.mail.properties.mail.smtp.auth=false
spring.mail.properties.mail.smtp.starttls.enable=false
spring.mail.properties.mail.smtp.starttls.required=false
```

Os e-mails ficam visíveis em `http://localhost:8025`.

#### Erro `PKIX path building failed`

Se o envio falhar com `Could not convert socket to TLS` e `PKIX path building failed`, o Java não confia no certificado apresentado pelo servidor SMTP. Possíveis causas incluem antivírus com inspeção SSL, proxy de rede ou problemas no truststore do Java.

Soluções:

- Desativar a inspeção SSL/e-mail do antivírus ou excluir o `java.exe` dela.
- Importar o certificado raiz confiável no truststore do Java, quando apropriado:

```bash
keytool -importcert -alias smtp-ca -file certificado.crt \
  -keystore "$JAVA_HOME/lib/security/cacerts" -storepass changeit
```

- Somente em desenvolvimento, confiar diretamente no host SMTP:

```properties
spring.mail.properties.mail.smtp.ssl.trust=smtp.gmail.com
```

> Essa última configuração flexibiliza a validação do certificado. Não é recomendada para produção.

### 6. Banco de dados e schema

O Hibernate está configurado com:

```properties
spring.jpa.hibernate.ddl-auto=update
```

Essa configuração permite que o Hibernate crie e atualize automaticamente o schema conforme as entidades JPA, incluindo as tabelas `refresh_tokens` e `password_change_codes`. O Flyway está desabilitado (`spring.flyway.enabled=false`).

> `ddl-auto=update` é cômodo em desenvolvimento, mas não é recomendado em produção. Nesse caso, habilite o Flyway e versione o schema em migrations.

### 7. Executar a aplicação

Linux, macOS ou Git Bash:

```bash
./mvnw spring-boot:run
```

Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

Também é possível executar a classe `Lab09Application` pelo IntelliJ.

A API estará disponível em:

```text
http://localhost:8080
```

Para criar o primeiro usuário, utilize o endpoint de [cadastro](#cadastro).

## Documentação da API

A documentação interativa está disponível pelo Swagger:

[http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)

No Swagger, é possível consultar os endpoints, visualizar os contratos e executar requisições.

Para acessar rotas privadas, utilize o botão **Authorize** e informe o access token obtido no login.

## Endpoints

A API é privada por padrão. Apenas os endpoints explicitamente configurados como públicos dispensam autenticação.

| Método | Endpoint | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/auth/register` | Público | Cadastro de usuário |
| `POST` | `/auth/login` | Público | Autenticação |
| `POST` | `/auth/refresh` | Público + cookie | Renovação da sessão |
| `POST` | `/auth/logout` | Público + cookie | Encerramento da sessão |
| `GET` | `/auth/public-key` | Público | Disponibiliza a chave pública |
| `GET` | `/auth/me` | Privado | Consulta o usuário autenticado |
| `GET` | `/users` | Privado | Lista usuários (sem `size`, lista tudo; com `size` e `page`, pagina) |
| `GET` | `/users/{id}` | Privado | Consulta um usuário (`MANAGER` ou o próprio usuário) |
| `PATCH` | `/users/me` | Privado | Atualiza nome e/ou e-mail do usuário logado |
| `POST` | `/users/me/password/code` | Privado | Troca de senha, etapa 1: envia o código por e-mail |
| `PATCH` | `/users/me/password` | Privado | Troca de senha, etapa 2: confirma o código |
| `GET` | `/health` | Público | Verifica o estado da aplicação |
| `GET` | `/swagger-ui/**` | Público | Documentação Swagger |
| `GET` | `/v3/api-docs/**` | Público | Especificação OpenAPI |

As demais rotas exigem:

```http
Authorization: Bearer <access_token>
```

### Cadastro

```http
POST /auth/register
```

Exemplo de requisição:

```json
{
  "name": "Usuário Teste",
  "email": "user@test.com",
  "cpf": "12345678901",
  "phone": "83999999999",
  "password": "senha1234"
}
```

Regras:

| Campo | Validação |
|---|---|
| `name` | Obrigatório, até 100 caracteres |
| `email` | Obrigatório, válido, até 254 caracteres e único |
| `cpf` | Obrigatório, 11 dígitos (apenas números) |
| `phone` | Obrigatório, 10 ou 11 dígitos (DDD + número) |
| `password` | Obrigatório, entre 8 e 72 caracteres |

A senha é armazenada com BCrypt e nunca é devolvida. A role padrão é definida pela aplicação e não pode ser escolhida durante o cadastro.

| Resposta | Significado |
|---|---|
| 200 | Cadastro realizado |
| 400 | Dados inválidos |
| 409 | E-mail já cadastrado |

> **Atenção ao e-mail:** o login normaliza o e-mail (remove espaços e converte para minúsculas) antes de autenticar. Cadastre sempre o e-mail em minúsculas, ou o login não encontrará o usuário. O `PATCH /users/me` já normaliza o e-mail para minúsculas automaticamente.

### Login

```http
POST /auth/login
```

Requisição:

```json
{
  "email": "user@test.com",
  "password": "senha1234"
}
```

Resposta:

```json
{
  "accessToken": "eyJhbGciOiJSUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 900
}
```

O `expiresInSeconds` reflete o valor de `JWT_EXPIRATION`.

O login retorna:

- Access token no corpo da resposta.
- Refresh token em um cookie `HttpOnly`.

O refresh token nunca é retornado no corpo da resposta.

### Consultar usuário autenticado

```http
GET /auth/me
```

Requer access token válido. Retorna os dados do usuário autenticado, obtidos diretamente das claims do JWT (sem consulta ao banco).

> Como esses dados vêm das claims, após trocar nome ou e-mail em `PATCH /users/me` o access token atual continua com os valores antigos até expirar ou ser renovado.

### Renovar sessão

```http
POST /auth/refresh
```

Utiliza o refresh token presente no cookie `refresh_token`.

A cada renovação:

1. O refresh token atual é validado.
2. O token utilizado é revogado.
3. Um novo refresh token é gerado.
4. Um novo access token é emitido.
5. O novo refresh token é enviado no cookie.

Se um refresh token já utilizado for apresentado novamente, a aplicação identifica o possível reuso e revoga todas as sessões do usuário.

### Logout

```http
POST /auth/logout
```

Revoga somente o refresh token da sessão atual e remove o cookie do navegador.

- Não exige access token válido.
- Retorna `204 No Content`.
- É idempotente.
- As demais sessões do usuário permanecem ativas.

### Atualizar nome e e-mail

```http
PATCH /users/me
```

Requer access token. Atualização parcial: campo ausente ou `null` não é alterado.

```json
{
  "name": "Novo Nome",
  "email": "novo@test.com"
}
```

| Campo | Regra |
|---|---|
| `name` | Opcional. 1 a 100 caracteres (espaços nas pontas são removidos) |
| `email` | Opcional. E-mail válido, 1 a 254 caracteres. É convertido para minúsculas e deve ser único |

Respostas: `200` com o usuário atualizado, `400` para dados inválidos e `409` se o e-mail já pertence a outro usuário. Enviar o próprio e-mail atual é permitido.

### Trocar a senha

A troca de senha acontece em duas etapas e exige confirmação por código enviado ao e-mail cadastrado. Ambas as rotas exigem access token.

**Etapa 1: pedir o código**

```http
POST /users/me/password/code
```

```json
{
  "newPassword": "novaSenha123",
  "confirmNewPassword": "novaSenha123"
}
```

| Campo | Regra |
|---|---|
| `newPassword` | Obrigatório. Mínimo de 8 caracteres e no máximo 72 **bytes** (limite do BCrypt). Deve ser diferente da senha atual |
| `confirmNewPassword` | Obrigatório. Deve ser igual a `newPassword` |

Se estiver tudo certo, a API responde `204`, gera um código de 6 dígitos e o envia por e-mail. A nova senha já fica guardada com hash BCrypt, aguardando a confirmação.

**Etapa 2: confirmar o código**

```http
PATCH /users/me/password
```

```json
{
  "code": "123456"
}
```

Se o código estiver correto, a senha é alterada, **todos os refresh tokens do usuário são revogados**, o cookie de refresh é limpo e a API responde `204`. Depois disso, é necessário fazer login novamente. O access token atual continua válido até expirar.

Regras do código:

| Regra | Valor |
|---|---|
| Validade | 10 minutos |
| Tentativas erradas | No máximo 5; depois disso o pedido é descartado e é preciso pedir outro código |
| Reenvio | Um novo código só pode ser pedido após 60 segundos (senão `429`) |
| Novo pedido | Substitui o código anterior |
| Armazenamento | O código e a nova senha ficam com hash; nada é guardado em texto puro |

Erros: `400` (campos inválidos, senhas diferentes, nova senha igual à atual, código inválido ou expirado), `429` (reenvio antes de 60 s) e `503` (falha no envio do e-mail; nada fica pendente).

### Respostas de erro

Os erros seguem o formato `StandardError`:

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
| Campos vazios ou inválidos | 400 | `Validation error` |
| E-mail já cadastrado (`/auth/register` ou `PATCH /users/me`) | 409 | `Conflict` |
| E-mail ou senha incorretos | 401 | `Authentication error` |
| Rota privada sem token | 401 | `Unauthorized` |
| Token malformado ou com assinatura inválida | 401 | `Invalid token` |
| Token expirado | 401 | `Token expired` |
| Autenticado, mas sem a role exigida | 403 | `Forbidden` |
| Código de troca de senha inválido, expirado ou com tentativas esgotadas | 400 | - |
| Nova senha igual à atual | 400 | - |
| Novo código pedido antes de 60 segundos | 429 | - |
| Falha ao enviar o e-mail (SMTP indisponível ou mal configurado) | 503 | - |

Nas respostas 401 por falta ou invalidez do token, a API também envia o header `WWW-Authenticate: Bearer`.

> **Postman:** nos endpoints públicos (`/auth/login` e `/auth/register`), deixe a aba **Authorization** em **No Auth**. Um `Authorization: Bearer` herdado da collection (principalmente com token vencido) faz o Spring Security rejeitar a requisição com 401 antes de chegar ao endpoint.

## Segurança e autenticação

### Access Token e Refresh Token

| Característica | Access Token | Refresh Token |
|---|---|---|
| Formato | JWT | Token opaco |
| Assinatura | RS256 | Não possui |
| Armazenamento | Em memória no cliente | Cookie HttpOnly |
| Persistência no banco | Não | Hash SHA-256 |
| Finalidade | Acessar recursos protegidos | Renovar a sessão |
| Validade | Curta (`JWT_EXPIRATION`) | Mais longa (`JWT_REFRESH_EXPIRATION`) |

O refresh token possui 256 bits de aleatoriedade. O banco armazena somente seu hash SHA-256, nunca o valor original.

A rotação utiliza bloqueio pessimista no banco para impedir que requisições simultâneas com o mesmo token gerem sessões válidas duplicadas.

Na prática, cada refresh token corresponde a uma sessão (um login em um dispositivo). Revogar o token encerra a sessão: o access token já emitido continua válido até expirar, mas não pode mais ser renovado.

### Cookies

O cookie `refresh_token` possui as seguintes características:

| Atributo | Configuração |
|---|---|
| Nome | `refresh_token` |
| HttpOnly | Sempre habilitado |
| Path | `/auth` |
| Max-Age | Definido por `JWT_REFRESH_EXPIRATION` |
| Secure | Configurável por `COOKIE_SECURE` |
| SameSite | Configurável por `COOKIE_SAME_SITE` |

### CORS e proteção contra CSRF

A aplicação utiliza:

- `CorsConfig`: permite somente as origens configuradas.
- `OriginCheckFilter`: valida o header `Origin` nos endpoints `/auth/refresh` e `/auth/logout`.
- Cookie com `SameSite`: adiciona uma camada de proteção contra envio indevido de cookies.

O CSRF padrão do Spring Security está desabilitado porque a API utiliza JWT stateless no header `Authorization`. Os endpoints que dependem de cookies possuem validação específica de origem.

### Autorização por roles

O JWT contém a claim `role`, que é convertida pelo Spring Security em uma authority com prefixo `ROLE_`.

Exemplo:

```java
@PreAuthorize("hasRole('MANAGER')")
@GetMapping("/relatorios")
public ResponseEntity<?> relatorios() {
    // ...
}
```

Um usuário autenticado sem a permissão necessária recebe `403 Forbidden`.

## Integração com outros microsserviços

O RS256 permite que outros serviços validem os JWTs sem compartilhar a chave privada.

Fluxo:

1. O usuário realiza login no StackFlow.
2. O Spring Boot gera o access token utilizando a chave privada.
3. O cliente recebe o access token e o refresh token.
4. O cliente envia o access token aos serviços protegidos.
5. Os serviços validam a assinatura utilizando a chave pública.
6. Quando o access token expira, o cliente solicita a renovação ao StackFlow.

Somente o StackFlow conhece e valida os refresh tokens.

### Claims do JWT

| Claim | Descrição |
|---|---|
| `iss` | Emissor: `StackFlow` |
| `sub` | Identificação do usuário (e-mail) |
| `uid` | ID do usuário (UUID). Prefira esta claim para identificar o usuário, pois o e-mail pode mudar |
| `name` | Nome do usuário |
| `role` | Perfil do usuário |
| `iat` | Data de emissão |
| `exp` | Data de expiração |

Os serviços consumidores devem validar a assinatura, o algoritmo RS256, o emissor e a expiração.

### Obtendo a chave pública

```bash
curl http://localhost:8080/auth/public-key
```

O endpoint retorna a chave pública no formato PEM. A chave privada nunca é exposta.

### Exemplo de validação no Node.js

```javascript
import jwt from 'jsonwebtoken';

const response = await fetch('http://localhost:8080/auth/public-key');
const publicKey = await response.text();

const payload = jwt.verify(token, publicKey, {
  algorithms: ['RS256'],
  issuer: 'StackFlow',
});
// payload.uid  -> ID do usuário (use para identificar; o e-mail pode mudar)
// payload.sub  -> e-mail do usuário no momento do login
// payload.role -> perfil do usuário
```

A biblioteca valida automaticamente a expiração (`exp`).

### Integração Node.js com a API

O projeto possui um cliente HTTP em `src/test/node/auth-client.mjs`, que demonstra:

- Login.
- Armazenamento e envio manual do cookie.
- Renovação do access token.
- Logout.
- Consulta do usuário autenticado.
- Renovação automática ao receber 401 por meio de `authedFetch`.

## Limpeza de refresh tokens

A aplicação possui o `RefreshTokenCleanupJob`, responsável por remover refresh tokens expirados do banco.

A execução padrão ocorre diariamente às 03:00.

Configuração:

```properties
app.refresh-cleanup.cron=0 0 3 * * *
```

O job remove tokens expirados, mas preserva tokens revogados que ainda estão dentro da validade. Essa preservação é necessária para que a aplicação consiga identificar tentativas de reutilização de refresh tokens.

## Health Check

```http
GET /health
```

Resposta:

```json
{
  "status": "UP"
}
```

## Estrutura da segurança

| Classe | Responsabilidade |
|---|---|
| `SecurityConfig` | Configura autenticação, autorização e segurança HTTP |
| `CorsConfig` | Configura as origens permitidas |
| `OriginCheckFilter` | Valida a origem das requisições com cookies |
| `JwtConfig` | Carrega as chaves RSA e configura encoder/decoder |
| `JwtService` | Gera os access tokens |
| `AuthService` | Gerencia cadastro e autenticação |
| `RefreshTokenService` | Cria, rotaciona e revoga refresh tokens |
| `RefreshCookieFactory` | Configura os cookies de sessão |
| `RefreshTokenEntity` | Representa os refresh tokens persistidos |
| `RefreshTokenRepository` | Acesso aos refresh tokens no banco |
| `RefreshTokenCleanupJob` | Remove refresh tokens expirados |
| `SecurityExceptionDelegate` | Encaminha erros de segurança |
| `GlobalExceptionHandler` | Padroniza as respostas de erro |
| `AuthResource` | Endpoints de autenticação |
| `PublicKeyResource` | Disponibiliza a chave pública |

### Perfil e troca de senha

| Classe | Responsabilidade |
|---|---|
| `UserResource` | Endpoints `GET /users`, `GET /users/{id}`, `PATCH /users/me`, `POST /users/me/password/code` e `PATCH /users/me/password` |
| `UserService` | Consulta usuários e atualiza nome/e-mail, validando duplicidade (inclusive em concorrência, via constraint única) |
| `PasswordChangeService` | Gera o código, guarda o pedido pendente, valida o código (validade, tentativas e reenvio), rejeita senha igual à atual e aplica a nova senha |
| `PasswordChangeCodeEntity` / `PasswordChangeCodeRepository` | Pedido pendente de troca de senha, um por usuário, com hash do código e da nova senha |
| `MailService` | Envia o e-mail com o código via `JavaMailSender` |
| `RefreshTokenRevoker` | Interface usada pelo `PasswordChangeService` para revogar os refresh tokens, implementada pelo `RefreshTokenService` |
| `UpdateProfileRequest` | DTO do `PATCH /users/me` |
| `RequestPasswordChangeRequest` / `ConfirmPasswordChangeRequest` | DTOs das etapas 1 e 2 da troca de senha |
| `InvalidVerificationCodeException` / `SamePasswordException` | Código inválido ou expirado; nova senha igual à atual (ambos 400) |

A validação do access token em cada requisição é feita pelo `BearerTokenAuthenticationFilter` do Spring Security (habilitado pelo `oauth2ResourceServer`), que lê o header `Authorization`, verifica a assinatura e a expiração com o `JwtDecoder` e popula o `SecurityContext`.

## Testes automatizados

O projeto possui testes Java e testes de integração em Node.js.

### Testes Java

Execute:

```bash
./mvnw test
```

No Windows PowerShell:

```powershell
.\mvnw.cmd test
```

O perfil de teste utiliza:

- Banco separado: `lab09_test`.
- Hibernate `create-drop`.
- Flyway desabilitado.
- Chaves RSA configuradas por variáveis de ambiente.
- Configurações específicas de CORS e cookies.
- SMTP apontando para `localhost:1025`, **sem usar o Gmail**. Testes que disparam e-mail devem mockar o `JavaMailSender` (`@MockitoBean`) ou ter um servidor SMTP de teste, como o MailHog, nessa porta. Caso contrário, o envio falha com 503.

Principais cenários cobertos:

- Login e validação das claims do JWT.
- Cadastro e validação dos usuários.
- Rotas públicas e privadas.
- Tokens inválidos, expirados ou assinados com outra chave.
- Rotação e reutilização de refresh tokens.
- Logout e revogação de sessões.
- CORS, cookies e proteção contra CSRF.
- Limpeza agendada de refresh tokens.
- Atualização de perfil e validação de e-mail duplicado.
- Troca de senha: envio do código por e-mail, senha igual à atual, expiração, limite de tentativas, reenvio e revogação dos refresh tokens.
- Validação dos DTOs (confirmação de senha, limite de 72 bytes, código com 6 dígitos, normalização do e-mail).

### Testes de integração Node.js

Os testes ficam em:

```text
src/test/node/
├── auth-client.mjs
└── auth-flow.test.mjs
```

São executados com o runner nativo do Node.js e não fazem parte da execução do Maven.

**Pré-requisitos:**

- Node.js 20 ou superior.
- API em execução.
- Origem utilizada nos testes configurada em `CORS_ALLOWED_ORIGINS`.

Linux, macOS ou Git Bash:

```bash
cd src/test/node

BASE_URL=http://localhost:8080 \
ORIGIN=http://localhost:5173 \
node --test auth-flow.test.mjs
```

Windows PowerShell:

```powershell
cd src\test\node

$env:BASE_URL = "http://localhost:8080"
$env:ORIGIN = "http://localhost:5173"

node --test auth-flow.test.mjs
```

Os testes verificam login, refresh, logout, cookies, CORS, reuso de tokens e renovação automática de access token.

## Integração contínua com Jenkins

O [Jenkinsfile](Jenkinsfile) executa `clean verify` com o Maven Wrapper, inicia o JAR gerado e aguarda `/health` antes de rodar os testes HTTP. O Jenkins publica os relatórios JUnit das duas etapas e arquiva o JAR se ambas passarem. A entrega termina nesse artefato, sem deploy automático.

### 1. Iniciar o Jenkins local

Com o Docker Desktop em execução, rode na raiz do projeto:

```powershell
docker compose -f compose.jenkins.yaml up -d --build
docker compose -f compose.jenkins.yaml exec jenkins cat /var/jenkins_home/secrets/initialAdminPassword
```

Abra [localhost:8081](http://localhost:8081), use a senha inicial, instale os plugins sugeridos e crie o administrador. Confira se **Pipeline**, **Git** e **JUnit** estão instalados. Se o arquivo da senha ainda não existir, aguarde o Jenkins iniciar e repita o segundo comando.

### 2. Conectar o agente de build

O controlador fica no Docker. O agente roda no Windows ou Linux da máquina que tem acesso ao Docker local. Na conta que executará o agente, confira `git --version`, `java -version`, `javac -version`, `node --version` e `docker info`. Use JDK 25 ou superior, com `JAVA_HOME` e `PATH` configurados, e Node.js 22 ou superior.

Se o IntelliJ instalou o JDK na sua pasta de usuário, ajuste o nome da versão e execute no mesmo PowerShell em que iniciará o agente:

```powershell
$env:JAVA_HOME = "$HOME\.jdks\openjdk-26.0.1"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```

1. Em **Manage Jenkins → Nodes → New Node**, crie um **Permanent Agent** chamado `stockflow`.
2. Em **Remote root directory**, use uma pasta exclusiva fora do repositório, como `C:\jenkins-agent`. Configure um executor e preencha **Labels** com `stockflow`, conforme o `Jenkinsfile`.
3. Em **Launch method**, selecione **Launch agent by connecting it to the controller** e habilite **WebSocket**. Salve.
4. Abra a página do agente, baixe o `agent.jar` e execute o comando exibido pelo Jenkins no terminal da máquina do agente, usando `http://localhost:8081/` e `-webSocket`. Mantenha o processo ativo. Guarde o segredo de conexão fora do Git.

Use esse agente apenas com código de confiança, pois os builds têm acesso ao Docker da máquina.

### 3. Executar a CI em pushes e pull requests

A [imagem do Jenkins](ci/jenkins/Dockerfile) instala os plugins e cria o job [stockflow-ci](http://localhost:8081/job/stockflow-ci/) se ele ainda não existir no volume. A [configuração do Multibranch Pipeline](ci/jenkins/stockflow-ci.xml) monitora `lab09-stock/springboot` por duas fontes independentes.

| Fonte | Filtro | O que o Jenkins testa |
|---|---|---|
| `stockflow-push` | `^(main\|feature/.+)$` | A revisão da branch, inclusive quando há PR aberto |
| `stockflow-pr` | Destino `^main$` | O merge proposto pelo PR interno com a versão atual da `main` |

A primeira fonte usa Git diretamente para descobrir branches, sem consumir uma consulta à API do GitHub por branch. A segunda usa **GitHub → Discover pull requests from origin** e o filtro de destino do [SCM Filter Branch PR](https://plugins.jenkins.io/scm-filter-branch-pr/). PRs de forks ficam fora do agente local, que tem acesso ao Docker.

Cada revisão avaliada precisa conter `Jenkinsfile` e `ci/verify.mjs`. Após integrar a configuração à `main`, atualize as branches antigas com as alterações da `main`. Para ajustar um job já existente, use **Configure** no Jenkins. Reconstruir a imagem preserva as configurações salvas no volume.

#### Disparo com Jenkins local

O job consulta o repositório a cada cinco minutos. Mantenha o controlador e o agente ligados. Vários pushes entre duas consultas podem resultar em um único build da revisão mais recente. Para antecipar a consulta, use **Scan Multibranch Pipeline Now**. Acompanhe **Scan Multibranch Pipeline Log**. Para evitar pausas no monitoramento de PRs por limite de consultas anônimas, configure uma credencial de leitura do repositório e dos PRs na fonte GitHub em **Configure → Branch Sources**.

#### Disparo por webhook

Para receber eventos diretamente do GitHub, configure também a fonte de branches como **GitHub** com credencial de leitura, **Discover branches → All branches** e o mesmo filtro de nome. Mantenha a descoberta de PRs apenas na segunda fonte. Disponibilize o [endpoint do Jenkins](https://plugins.jenkins.io/github/) em uma URL HTTPS acessível ao GitHub. [O GitHub não aceita localhost](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/troubleshooting-webhooks#url-host-localhost-is-not-supported). O painel pode continuar privado.

Em **Settings → Webhooks → Add webhook** do repositório, use a URL do endpoint (por exemplo, `https://ci.example.com/github-webhook/`), o tipo `application/json` e os eventos **Pushes** e **Pull requests**. Configure a [validação do segredo do webhook](https://docs.github.com/en/webhooks/using-webhooks/best-practices-for-using-webhooks) no receptor e no GitHub. Confira a entrega em **Recent Deliveries**.

#### Como validar

| Ação | Resultado esperado |
|---|---|
| Push em `feature/login` ou `feature/equipe/login` | Build da branch |
| Push em `develop` sem PR | Nenhum build |
| Abrir ou enviar novos commits para um PR interno com destino à `main` | Build do PR |
| Push em `feature/login` com PR aberto para `main` | Dois builds, um da branch e outro do merge proposto |
| Abrir um PR para outra branch | Nenhum build de PR |
| Push direto ou merge na `main` | Build da `main` |

### Reproduzir o build sem Jenkins

Na raiz do projeto, execute os comandos em ordem. Continue para o segundo somente se o primeiro passar.

```powershell
node ci/verify.mjs java
node ci/verify.mjs http
```

O [script de CI](ci/verify.mjs) usa o perfil `test`, cria chaves RSA temporárias e um PostgreSQL 17 descartável por etapa, em portas locais livres. Não é necessário criar `.env`, configurar Gmail nem iniciar a API. Os relatórios ficam em `target/surefire-reports/` e `target/node-tests.xml`.

Para parar o controlador e manter os dados no volume, execute `docker compose -f compose.jenkins.yaml down`.

## Problemas comuns

| Problema | Possível solução |
|---|---|
| `relation "users" does not exist` | Verifique o banco conectado e a criação das tabelas |
| Erro de conexão com PostgreSQL | Verifique se o serviço está ativo e confira as variáveis do banco |
| Erro ao carregar chaves RSA | Confira os caminhos e os arquivos em `keys/` |
| `Could not resolve placeholder 'MAIL_USERNAME'` | Variáveis de e-mail ausentes no `.env` |
| Login retorna 401 | Confira e-mail (cadastrado em minúsculas), senha e header `Authorization` |
| Cadastro retorna 400 | Verifique os campos e suas validações |
| Cadastro retorna 409 | O e-mail já está cadastrado |
| `/auth/me` retorna 401 | Verifique o access token (ausente, expirado, malformado ou de outra chave) |
| `/auth/refresh` retorna 401 | O cookie pode estar ausente, expirado, revogado ou reutilizado |
| Cookie não é enviado pelo navegador | Verifique `credentials: 'include'`, CORS, Secure e SameSite. Com `COOKIE_SECURE=true` em HTTP, o navegador descarta o cookie |
| Erro 403 de CORS | Confira `CORS_ALLOWED_ORIGINS` e reinicie a aplicação |
| Aplicação não inicia com `SameSite=None` | Configure `COOKIE_SECURE=true` |
| `POST /users/me/password/code` retorna 503 | Falha no envio do e-mail. Veja o log da aplicação e a [seção 5](#5-configurar-o-envio-de-e-mail) |
| Log com `AuthenticationFailedException` / `535` | `MAIL_USERNAME` ou `MAIL_PASSWORD` incorretos; no Gmail, use uma senha de app sem espaços |
| Log com `PKIX path building failed` | Antivírus ou proxy interceptando o TLS do SMTP. Veja [Erro PKIX](#erro-pkix-path-building-failed) |
| `POST /users/me/password/code` retorna 429 | Novo código pedido antes de 60 segundos |
| `POST /users/me/password/code` retorna 400 | Senhas diferentes, fora das regras ou igual à senha atual |
| `PATCH /users/me/password` retorna 400 | Código errado, expirado ou com mais de 5 tentativas; peça um novo código |
| Testes Node retornam `ECONNREFUSED` | Inicie a API e confira `BASE_URL` |
| Testes falham por falta do Docker | Inicie o Docker quando algum teste depender de Testcontainers |

---

**StackFlow** — Projeto de desenvolvimento Back-End com Java e Spring Boot, criado para aplicar e aprofundar conhecimentos em APIs REST, autenticação, autorização e práticas de segurança.
