// Mostra como um servidor Node (SSR, BFF, script) conversa com o backend:

export const COOKIE_NAME = 'refresh_token';

export class AuthClient {
    constructor({ baseUrl = 'http://localhost:8080', origin = 'http://localhost:3000' } = {}) {
        this.baseUrl = baseUrl;
        this.origin = origin;
        this.refreshToken = null; // "cookie jar" de um cookie só
        this.accessToken = null;
    }

    /** Requisição crua: devolve a Response e atualiza o cookie guardado se houver Set-Cookie. */
    async request(path, { method = 'GET', body, cookie = this.refreshToken, origin = this.origin, token } = {}) {
        const headers = {};
        if (origin) headers.Origin = origin;
        if (body !== undefined) headers['Content-Type'] = 'application/json';
        if (cookie) headers.Cookie = `${COOKIE_NAME}=${cookie}`;
        if (token) headers.Authorization = `Bearer ${token}`;

        const res = await fetch(`${this.baseUrl}${path}`, {
            method,
            headers,
            body: body !== undefined ? JSON.stringify(body) : undefined,
        });

        const sc = AuthClient.refreshSetCookie(res);
        if (sc) this.refreshToken = AuthClient.cookieValue(sc) || null; // valor vazio = cookie removido
        return res;
    }

    static refreshSetCookie(res) {
        return res.headers.getSetCookie().find((c) => c.startsWith(`${COOKIE_NAME}=`));
    }

    static cookieValue(setCookie) {
        return setCookie.split(';')[0].slice(COOKIE_NAME.length + 1);
    }

    static accessTokenOf(body) {
        return body?.accessToken ?? body?.access_token ?? body?.token ?? null;
    }

    register(user) {
        return this.request('/auth/register', { method: 'POST', body: user, cookie: null });
    }

    async login(email, password) {
        const res = await this.request('/auth/login', { method: 'POST', body: { email, password }, cookie: null });
        if (res.ok) this.accessToken = AuthClient.accessTokenOf(await res.clone().json());
        return res;
    }

    async refresh() {
        const res = await this.request('/auth/refresh', { method: 'POST' });
        if (res.ok) this.accessToken = AuthClient.accessTokenOf(await res.clone().json());
        return res;
    }

    async logout() {
        const res = await this.request('/auth/logout', { method: 'POST' });
        this.accessToken = null;
        return res;
    }

    me() {
        return this.request('/auth/me', { token: this.accessToken, cookie: null });
    }

    /** Chamada autenticada que renova o access token uma vez se vier 401. */
    async authedFetch(path, options = {}) {
        let res = await this.request(path, { ...options, token: this.accessToken, cookie: null });
        if (res.status === 401 && this.refreshToken) {
            const r = await this.refresh();
            if (r.ok) res = await this.request(path, { ...options, token: this.accessToken, cookie: null });
        }
        return res;
    }
}

// ----- utilitários de dados de teste -----

export function randomCpf() {
    const d = Array.from({ length: 9 }, () => Math.floor(Math.random() * 10));
    const dv = (arr) => {
        const sum = arr.reduce((acc, n, i) => acc + n * (arr.length + 1 - i), 0);
        const r = (sum * 10) % 11;
        return r === 10 ? 0 : r;
    };
    d.push(dv(d));
    d.push(dv(d));
    return d.join('');
}

export function randomUser() {
    const id = `${Date.now()}${Math.floor(Math.random() * 1000)}`;
    return {
        name: 'Teste Node',
        email: `node-${id}@example.com`,
        cpf: randomCpf(),
        phone: `119${String(Math.floor(10_000_000 + Math.random() * 90_000_000))}`,
        password: 'Senha@12345',
    };
}