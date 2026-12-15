# StackFlow

API REST de autenticação e gerenciamento de sessões, desenvolvida com Java e Spring Boot. Utiliza JWT com RS256, refresh tokens com rotação, Spring Security e PostgreSQL.

## Tecnologias

- Java 25
- Spring Boot 4.2.0
- Spring Security OAuth2 Resource Server
- Spring Data JPA / Hibernate
- PostgreSQL 17
- JWT com RS256 (Nimbus)
- Refresh Token com hash SHA-256, rotação e detecção de reuso
- BCrypt para hash de senhas
- Maven Wrapper
- Springdoc OpenAPI / Swagger UI
- Node.js para testes de integração HTTP

> O Flyway está desabilitado no momento. O gerenciamento do schema é feito pelo Hibernate.

## Funcionalidades

- Cadastro e autenticação de usuários.
- Autorização baseada em roles.
- Geração e validação de JWT com RS256.
- Refresh Token armazenado no banco somente como hash SHA-256.
- Rotação automática de refresh tokens.
- Detecção de reutilização de tokens e revogação das sessões.
- Logout com revogação da sessão atual.
- Cookies HttpOnly com configuração de Secure e SameSite.
- Proteção de endpoints com CORS e validação de Origin.
- Limpeza agendada de refresh tokens expirados.
- Documentação interativa com Swagger.
- Testes automatizados com Java e Node.js.

## Pré-requisitos

- JDK 25 ou superior.
- PostgreSQL 17.
- OpenSSL.
- Git.
- Node.js 20 ou superior (para os testes de integração).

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

Outros serviços podem obter a chave pública pelo endpoint:

```http
GET /auth/public-key
```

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

# JWT
JWT_PRIVATE_KEY_PATH=./keys/private.pem
JWT_PUBLIC_KEY_PATH=./keys/public.pem
JWT_EXPIRATION=3600
JWT_REFRESH_EXPIRATION=604800

# Cookies
COOKIE_SECURE=false
COOKIE_SAME_SITE=Strict

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:5173
```

O `application.properties` importa automaticamente o arquivo `.env`, caso exista:

```properties
spring.config.import=optional:file:.env[.properties]
```

#### Variáveis disponíveis

| Variável                 | Descrição                                       |
| ------------------------ | ----------------------------------------------- |
| `DB_URL`                 | URL de conexão com o PostgreSQL                 |
| `DB_USERNAME`            | Usuário do banco                                |
| `DB_PASSWORD`            | Senha do banco                                  |
| `JWT_PRIVATE_KEY_PATH`   | Caminho da chave privada                        |
| `JWT_PUBLIC_KEY_PATH`    | Caminho da chave pública                        |
| `JWT_EXPIRATION`         | Validade do access token, em segundos           |
| `JWT_REFRESH_EXPIRATION` | Validade do refresh token, em segundos          |
| `COOKIE_SECURE`          | Define o atributo Secure do cookie              |
| `COOKIE_SAME_SITE`       | Define o atributo SameSite: Strict, Lax ou None |
| `CORS_ALLOWED_ORIGINS`   | Origens autorizadas, separadas por vírgula      |

**Configuração dos cookies:**

- Desenvolvimento HTTP: `COOKIE_SECURE=false`.
- Produção HTTPS: `COOKIE_SECURE=true`.
- `SameSite=None` exige `COOKIE_SECURE=true`.
- Não utilize `*` em `CORS_ALLOWED_ORIGINS`.

Em produção, configure explicitamente todas as variáveis.

### 5. Executar a aplicação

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

## Documentação da API

A documentação interativa está disponível pelo Swagger:

[http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)

No Swagger, é possível consultar os endpoints, visualizar os contratos e executar requisições.

Para acessar rotas privadas, utilize o botão **Authorize** e informe o access token obtido no login.

## Endpoints

A API é privada por padrão. Apenas os endpoints explicitamente configurados como públicos dispensam autenticação.

| Método | Endpoint           | Acesso           | Descrição                      |
| ------ | ------------------ | ---------------- | ------------------------------ |
| POST   | `/auth/register`   | Público          | Cadastro de usuário            |
| POST   | `/auth/login`      | Público          | Autenticação                   |
| POST   | `/auth/refresh`    | Público + cookie | Renovação da sessão            |
| POST   | `/auth/logout`     | Público + cookie | Encerramento da sessão         |
| GET    | `/auth/public-key` | Público          | Disponibiliza a chave pública  |
| GET    | `/auth/me`         | Privado          | Consulta o usuário autenticado |
| GET    | `/health`          | Público          | Verifica o estado da aplicação |
| GET    | `/swagger-ui/**`   | Público          | Documentação Swagger           |
| GET    | `/v3/api-docs/**`  | Público          | Especificação OpenAPI          |

As demais rotas exigem:

```http
Authorization: Bearer <access_token>
```

### Cadastro

Endpoint:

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

| Campo      | Validação                            |
| ---------- | ------------------------------------ |
| `name`     | Obrigatório, até 100 caracteres      |
| `email`    | Obrigatório, válido e único          |
| `cpf`      | Obrigatório, 11 dígitos              |
| `phone`    | Obrigatório, 10 ou 11 dígitos        |
| `password` | Obrigatório, entre 8 e 72 caracteres |

A senha é armazenada com BCrypt. A role padrão é definida pela aplicação e não pode ser escolhida durante o cadastro.

| Resposta | Significado          |
| -------- | -------------------- |
| 200      | Cadastro realizado   |
| 400      | Dados inválidos      |
| 409      | E-mail já cadastrado |

### Login

Endpoint:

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
  "expiresInSeconds": 3600
}
```

O login retorna:

- Access token no corpo da resposta.
- Refresh token em um cookie `HttpOnly`.

O refresh token nunca é retornado no corpo da resposta.

### Consultar usuário autenticado

Endpoint:

```http
GET /auth/me
```

Requer access token válido.

Retorna os dados do usuário autenticado, obtidos diretamente das claims do JWT.

### Renovar sessão

Endpoint:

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

Endpoint:

```http
POST /auth/logout
```

Revoga somente o refresh token da sessão atual e remove o cookie do navegador.

- Não exige access token válido.
- Retorna `204 No Content`.
- É idempotente.
- As demais sessões do usuário permanecem ativas.

## Segurança e autenticação

### Access Token e Refresh Token

| Característica        | Access Token                | Refresh Token    |
| --------------------- | --------------------------- | ---------------- |
| Formato               | JWT                         | Token opaco      |
| Assinatura            | RS256                       | Não possui       |
| Armazenamento         | Em memória no cliente       | Cookie HttpOnly  |
| Persistência no banco | Não                         | Hash SHA-256     |
| Finalidade            | Acessar recursos protegidos | Renovar a sessão |
| Validade              | Curta                       | Mais longa       |

O refresh token possui 256 bits de aleatoriedade. O banco armazena somente seu hash SHA-256, nunca o valor original.

A rotação utiliza bloqueio pessimista no banco para impedir que requisições simultâneas com o mesmo token gerem sessões válidas duplicadas.

### Cookies

O cookie `refresh_token` possui as seguintes características:

| Atributo | Configuração                          |
| -------- | ------------------------------------- |
| Nome     | `refresh_token`                       |
| HttpOnly | Sempre habilitado                     |
| Path     | `/auth`                               |
| Max-Age  | Definido por `JWT_REFRESH_EXPIRATION` |
| Secure   | Configurável por `COOKIE_SECURE`      |
| SameSite | Configurável por `COOKIE_SAME_SITE`   |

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

| Claim  | Descrição                         |
| ------ | --------------------------------- |
| `iss`  | Emissor: `StackFlow`              |
| `sub`  | Identificação do usuário (e-mail) |
| `name` | Nome do usuário                   |
| `role` | Perfil do usuário                 |
| `iat`  | Data de emissão                   |
| `exp`  | Data de expiração                 |

Os serviços consumidores devem validar a assinatura, o algoritmo RS256, o emissor e a expiração.

### Obtendo a chave pública

```bash
curl http://localhost:8080/auth/public-key
```

O endpoint retorna a chave pública no formato PEM.

### Exemplo de validação no Node.js

```javascript
import jwt from 'jsonwebtoken';

const response = await fetch(
  'http://localhost:8080/auth/public-key'
);

const publicKey = await response.text();

const payload = jwt.verify(token, publicKey, {
  algorithms: ['RS256'],
  issuer: 'StackFlow',
});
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

O job remove tokens expirados, mas preserva tokens revogados que ainda estão dentro da validade.

Essa preservação é necessária para que a aplicação consiga identificar tentativas de reutilização de refresh tokens.

## Health Check

Endpoint:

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

| Classe                      | Responsabilidade                                     |
| --------------------------- | ---------------------------------------------------- |
| `SecurityConfig`            | Configura autenticação, autorização e segurança HTTP |
| `CorsConfig`                | Configura as origens permitidas                      |
| `OriginCheckFilter`         | Valida a origem das requisições com cookies          |
| `JwtConfig`                 | Carrega as chaves RSA e configura encoder/decoder    |
| `JwtService`                | Gera os access tokens                                |
| `AuthService`               | Gerencia cadastro e autenticação                     |
| `RefreshTokenService`       | Cria, rotaciona e revoga refresh tokens              |
| `RefreshCookieFactory`      | Configura os cookies de sessão                       |
| `RefreshTokenEntity`        | Representa os refresh tokens persistidos             |
| `RefreshTokenRepository`    | Acesso aos refresh tokens no banco                   |
| `RefreshTokenCleanupJob`    | Remove refresh tokens expirados                      |
| `SecurityExceptionDelegate` | Encaminha erros de segurança                         |
| `GlobalExceptionHandler`    | Padroniza as respostas de erro                       |
| `AuthResource`              | Endpoints de autenticação                            |
| `PublicKeyResource`         | Disponibiliza a chave pública                        |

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

Principais cenários cobertos:

- Login e validação das claims do JWT.
- Cadastro e validação dos usuários.
- Rotas públicas e privadas.
- Tokens inválidos, expirados ou assinados com outra chave.
- Rotação e reutilização de refresh tokens.
- Logout e revogação de sessões.
- CORS, cookies e proteção contra CSRF.
- Limpeza agendada de refresh tokens.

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

## Problemas comuns

| Problema                                 | Possível solução                                                  |
| ---------------------------------------- | ----------------------------------------------------------------- |
| `relation "users" does not exist`        | Verifique o banco conectado e a criação das tabelas               |
| Erro de conexão com PostgreSQL           | Verifique se o serviço está ativo e confira as variáveis do banco |
| Erro ao carregar chaves RSA              | Confira os caminhos e os arquivos em `keys/`                      |
| Login retorna 401                        | Confira e-mail, senha e header `Authorization`                    |
| Cadastro retorna 400                     | Verifique os campos e suas validações                             |
| Cadastro retorna 409                     | O e-mail já está cadastrado                                       |
| `/auth/me` retorna 401                   | Verifique o access token                                          |
| `/auth/refresh` retorna 401              | O cookie pode estar ausente, expirado, revogado ou reutilizado    |
| Cookie não é enviado pelo navegador      | Verifique `credentials: 'include'`, CORS, Secure e SameSite       |
| Erro 403 de CORS                         | Confira `CORS_ALLOWED_ORIGINS` e reinicie a aplicação             |
| Aplicação não inicia com `SameSite=None` | Configure `COOKIE_SECURE=true`                                    |
| Testes Node retornam `ECONNREFUSED`      | Inicie a API e confira `BASE_URL`                                 |
| Testes falham por falta do Docker        | Inicie o Docker quando algum teste depender de Testcontainers     |

---

**StackFlow** —Projeto de desenvolvimento Back-End com Java e Spring Boot, criado para aplicar e aprofundar conhecimentos em APIs REST, autenticação, autorização e práticas de segurança.