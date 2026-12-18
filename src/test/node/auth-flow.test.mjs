// Testes de integração do fluxo de sessão via Node.js (>= 20), contra a API rodando.
//
//   BASE_URL=http://localhost:8080 ORIGIN=http://localhost:3000 node --test auth-flow.test.mjs
//
// Variáveis:
//   BASE_URL       URL da API                       (padrão http://localhost:8080)
//   ORIGIN         origem do front (em CORS_ALLOWED_ORIGINS)  (padrão http://localhost:3000)
//   EMAIL/PASSWORD usuário existente; se omitidos, o teste cadastra um usuário novo
//   EXPECT_SECURE=true         exige o atributo Secure no cookie
//   EXPECT_SAMESITE=Strict|Lax|None   exige esse SameSite (padrão: aceita qualquer válido)

import { test, before } from 'node:test';
import assert from 'node:assert/strict';
import { AuthClient, randomUser } from './auth-client.mjs';

const BASE_URL = process.env.BASE_URL ?? 'http://localhost:8080';
const ORIGIN = process.env.ORIGIN ?? 'http://localhost:3000';
const EVIL = 'https://evil.example';

let creds;
const newClient = () => new AuthClient({ baseUrl: BASE_URL, origin: ORIGIN });

before(async () => {
    if (process.env.EMAIL && process.env.PASSWORD) {
        creds = { email: process.env.EMAIL, password: process.env.PASSWORD };
        return;
    }
    const user = randomUser();
    const res = await newClient().register(user);
    assert.ok(res.ok, `cadastro falhou (${res.status}): ${await res.text()} — ajuste randomUser() às validações do UserRequest`);
    creds = { email: user.email, password: user.password };
});

async function loggedIn() {
    const c = newClient();
    const res = await c.login(creds.email, creds.password);
    assert.equal(res.status, 200);
    assert.ok(c.refreshToken, 'refresh_token não veio no Set-Cookie');
    return c;
}

test('login: access token no corpo e refresh somente no cookie, com atributos corretos', async () => {
    const c = newClient();
    const res = await c.login(creds.email, creds.password);
    assert.equal(res.status, 200);

    const body = await res.json();
    assert.ok(AuthClient.accessTokenOf(body), 'access token ausente no corpo');
    assert.ok(!JSON.stringify(body).includes(c.refreshToken), 'refresh token vazou no corpo da resposta');

    const sc = AuthClient.refreshSetCookie(res);
    assert.match(sc, /HttpOnly/i);
    assert.match(sc, /Path=\/auth/i);
    assert.match(sc, /SameSite=(Strict|Lax|None)/i);
    if (process.env.EXPECT_SAMESITE) assert.match(sc, new RegExp(`SameSite=${process.env.EXPECT_SAMESITE}`, 'i'));
    if (process.env.EXPECT_SECURE === 'true') assert.match(sc, /Secure/i);
    if (/SameSite=None/i.test(sc)) assert.match(sc, /Secure/i, 'SameSite=None exige Secure');
});

test('access token do login é aceito em rota protegida (/auth/me) e rota sem token dá 401', async () => {
    const c = await loggedIn();
    assert.equal((await c.me()).status, 200);
    assert.equal((await newClient().me()).status, 401);
});

test('refresh rotaciona o token e devolve novo access token', async () => {
    const c = await loggedIn();
    const before = c.refreshToken;
    const res = await c.refresh();
    assert.equal(res.status, 200);
    assert.notEqual(c.refreshToken, before);
    assert.equal((await c.me()).status, 200);
});

test('refresh sem cookie retorna 401', async () => {
    assert.equal((await newClient().refresh()).status, 401);
});

test('reuso de refresh token já rotacionado derruba todas as sessões', async () => {
    const c = await loggedIn();
    const old = c.refreshToken;
    assert.equal((await c.refresh()).status, 200);
    const current = c.refreshToken;

    const reuse = await c.request('/auth/refresh', { method: 'POST', cookie: old });
    assert.equal(reuse.status, 401);
    assert.match(AuthClient.refreshSetCookie(reuse) ?? '', /Max-Age=0/i, 'cookie deve ser removido no 401');

    const afterReuse = await c.request('/auth/refresh', { method: 'POST', cookie: current });
    assert.equal(afterReuse.status, 401);
});

test('logout: 204, cookie removido (Max-Age=0) e token não renova mais', async () => {
    const c = await loggedIn();
    const token = c.refreshToken;

    const out = await c.logout();
    assert.equal(out.status, 204);
    const cleared = AuthClient.refreshSetCookie(out);
    assert.ok(cleared, 'logout deve enviar Set-Cookie');
    assert.match(cleared, /Max-Age=0/i);
    assert.equal(AuthClient.cookieValue(cleared), '');
    assert.equal(c.refreshToken, null);

    const res = await c.request('/auth/refresh', { method: 'POST', cookie: token });
    assert.equal(res.status, 401);
});

test('logout encerra só a sessão atual', async () => {
    const a = await loggedIn();
    const b = await loggedIn();
    assert.equal((await a.logout()).status, 204);
    assert.equal((await b.refresh()).status, 200);
});

test('logout é idempotente (sem cookie, token desconhecido, token já revogado)', async () => {
    const c = newClient();
    assert.equal((await c.request('/auth/logout', { method: 'POST', cookie: null })).status, 204);
    assert.equal((await c.request('/auth/logout', { method: 'POST', cookie: 'token-invalido' })).status, 204);

    const s = await loggedIn();
    const token = s.refreshToken;
    assert.equal((await s.logout()).status, 204);
    assert.equal((await c.request('/auth/logout', { method: 'POST', cookie: token })).status, 204);
});

test('logout sem access token (expirado) funciona: só o cookie é necessário', async () => {
    const c = await loggedIn();
    c.accessToken = null;
    assert.equal((await c.logout()).status, 204);
});

test('CSRF: Origin não permitida é bloqueada em /auth/refresh e /auth/logout', async () => {
    const c = await loggedIn();
    const token = c.refreshToken;
    for (const path of ['/auth/refresh', '/auth/logout']) {
        const res = await c.request(path, { method: 'POST', origin: EVIL, cookie: token });
        assert.equal(res.status, 403, `${path} deveria bloquear Origin ${EVIL}`);
    }
    // o token não foi consumido pelas tentativas bloqueadas
    assert.equal((await c.refresh()).status, 200);
});

test('chamada server-side sem header Origin (Node/BFF) é aceita', async () => {
    const c = await loggedIn();
    const res = await c.request('/auth/refresh', { method: 'POST', origin: null });
    assert.equal(res.status, 200);
});

test('CORS preflight: credenciais só para a origem configurada', async () => {
    const ok = await fetch(`${BASE_URL}/auth/logout`, {
        method: 'OPTIONS',
        headers: { Origin: ORIGIN, 'Access-Control-Request-Method': 'POST' },
    });
    assert.equal(ok.headers.get('access-control-allow-origin'), ORIGIN);
    assert.equal(ok.headers.get('access-control-allow-credentials'), 'true');

    const bad = await fetch(`${BASE_URL}/auth/logout`, {
        method: 'OPTIONS',
        headers: { Origin: EVIL, 'Access-Control-Request-Method': 'POST' },
    });
    assert.equal(bad.headers.get('access-control-allow-origin'), null);
});

test('authedFetch renova o access token sozinho quando recebe 401', async () => {
    const c = await loggedIn();
    c.accessToken = 'token.invalido.expirado';
    const res = await c.authedFetch('/auth/me');
    assert.equal(res.status, 200);
});