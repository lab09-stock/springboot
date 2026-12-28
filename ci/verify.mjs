import { execFileSync, spawn } from 'node:child_process';
import { generateKeyPairSync, randomBytes } from 'node:crypto';
import { mkdtempSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createInterface } from 'node:readline';
import { setTimeout as delay } from 'node:timers/promises';
import { pathToFileURL } from 'node:url';

const stage = process.argv[2];
if (!['java', 'http'].includes(stage)) throw new Error('Use node ci/verify.mjs java ou http');

const keys = mkdtempSync(join(tmpdir(), 'stackflow-'));
const origin = 'http://localhost:3000';
const env = {
    ...process.env,
    SPRING_PROFILES_ACTIVE: 'test',
    DB_USERNAME: 'postgres',
    DB_PASSWORD: randomBytes(24).toString('hex'),
    MAIL_USERNAME: 'ci@stackflow.test',
    MAIL_PASSWORD: 'test',
    CORS_ALLOWED_ORIGINS: origin,
    ORIGIN: origin,
    EMAIL: '',
    PASSWORD: '',
};
let database;
let app;

function docker(...args) {
    return execFileSync('docker', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'] }).trim();
}

async function prepareDatabase() {
    database = docker('run', '--detach', '--rm', '-p', '127.0.0.1::5432',
        '-e', 'POSTGRES_DB=lab09_test', '-e', `POSTGRES_PASSWORD=${env.DB_PASSWORD}`,
        '--health-cmd', 'pg_isready -h 127.0.0.1 -U postgres -d lab09_test',
        '--health-interval', '1s', '--health-retries', '60', 'postgres:17-alpine');
    const address = docker('port', database, '5432/tcp');
    // O perfil test fixa localhost:5432. Sobrescreva a propriedade do Spring diretamente.
    env.SPRING_DATASOURCE_URL = env.DB_URL = `jdbc:postgresql://${address}/lab09_test`;
    for (let i = 0; i < 60; i++) {
        if (docker('inspect', '-f', '{{.State.Health.Status}}', database) === 'healthy') return;
        await delay(1000);
    }
    throw new Error('O PostgreSQL de teste não iniciou em 60 segundos');
}

async function testHttp() {
    const jar = readdirSync('target').find(name => name.endsWith('.jar'));
    if (!jar) throw new Error('Execute a etapa java antes da etapa http');
    app = spawn('java', ['-jar', `target/${jar}`, '--server.address=127.0.0.1', '--server.port=0'],
        { env, stdio: ['ignore', 'pipe', 'inherit'] });
    // Deixe o Tomcat reservar uma porta livre para este build.
    let port;
    app.on('error', error => console.error(error.message));
    createInterface({ input: app.stdout }).on('line', line => {
        console.log(line);
        port ??= line.match(/Tomcat started on port (\d+)/)?.[1];
    });
    for (let i = 0; i < 90; i++) {
        if (app.exitCode !== null) throw new Error('A API encerrou antes dos testes');
        if (port) {
            env.BASE_URL = `http://127.0.0.1:${port}`;
            const health = await fetch(`${env.BASE_URL}/health`, { signal: AbortSignal.timeout(2000) })
                .catch(() => null);
            if (health?.ok && (await health.json()).status === 'UP') {
                execFileSync(process.execPath, ['--test', '--test-reporter=spec',
                    '--test-reporter-destination=stdout', '--test-reporter=junit',
                    '--test-reporter-destination=target/node-tests.xml', 'src/test/node/auth-flow.test.mjs'],
                    { env, stdio: 'inherit' });
                return;
            }
        }
        await delay(1000);
    }
    throw new Error('A API não respondeu em /health');
}

try {
    const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    writeFileSync(join(keys, 'private.pem'), privateKey.export({ format: 'pem', type: 'pkcs8' }), { mode: 0o600 });
    writeFileSync(join(keys, 'public.pem'), publicKey.export({ format: 'pem', type: 'spki' }));
    env.JWT_PRIVATE_KEY_PATH = pathToFileURL(join(keys, 'private.pem')).pathname;
    env.JWT_PUBLIC_KEY_PATH = pathToFileURL(join(keys, 'public.pem')).pathname;
    await prepareDatabase();
    if (stage === 'java') {
        const args = ['-B', '-ntp', 'clean', 'verify'];
        if (process.platform === 'win32') {
            execFileSync('cmd.exe', ['/d', '/c', '.\\mvnw.cmd', ...args], { env, stdio: 'inherit' });
        } else {
            execFileSync('sh', ['mvnw', ...args], { env, stdio: 'inherit' });
        }
    } else {
        await testHttp();
    }
} finally {
    app?.kill();
    rmSync(keys, { recursive: true, force: true });
    if (database) docker('rm', '-f', database);
}
