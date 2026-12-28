import { spawnSync } from 'node:child_process';
import { readdirSync, readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import path from 'node:path';
import { parseEnv } from 'node:util';

const CONTENT_TYPES: Record<string, string> = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
};

/**
 * .env 없이 빌드할 환경변수. 이름과 기본값은 커밋된 .env.example에서 읽는다.
 * webpack은 .env보다 프로세스 환경변수를 먼저 쓰므로, .env가 있어도 여기 값이 이긴다.
 */
export function createBuildEnv(exampleEnv: string, processEnv: NodeJS.ProcessEnv) {
  return {
    ...processEnv,
    ...parseEnv(exampleEnv),
    // 셸이나 .env에 값이 있어도 실제 API·PostHog·Sentry로 나가지 않게 비운다.
    API_ORIGIN: '',
    POSTHOG_KEY: '',
    POSTHOG_HOST: '',
    SENTRY_DSN: '',
    // 비어 있으면 webpack이 치환하지 않아 브라우저에서 `process is not defined`가 난다.
    SENTRY_RELEASE: 'explore',
    SENTRY_ENVIRONMENT: 'explore',
    NODE_ENV: 'development',
  };
}

export function buildApp(root: string) {
  const env = createBuildEnv(readFileSync(path.join(root, '.env.example'), 'utf8'), process.env);
  const { status, stdout, stderr } = spawnSync('npm', ['run', 'predev'], {
    cwd: root,
    env,
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024,
  });
  if (status !== 0) throw new Error(`앱 빌드 실패\n${`${stdout}${stderr}`.slice(-3000)}`);
}

/**
 * 빌드 결과를 메모리에 올려 서빙한다. 탐색 중에 dist가 바뀌어도 영향이 없다.
 * webpack-dev-server는 목에 없는 API에도 index.html을 200으로 주지만, 여기서는 501을 줘서 빠진 목을 드러낸다.
 */
export async function serveApp(root: string, apiPrefix: string) {
  const dist = path.join(root, 'dist');
  const files = new Map<string, Buffer>();
  for (const entry of readdirSync(dist, { recursive: true, withFileTypes: true })) {
    if (!entry.isFile()) continue;
    const file = path.join(entry.parentPath, entry.name);
    files.set(`/${path.relative(dist, file).split(path.sep).join('/')}`, readFileSync(file));
  }
  files.set('/mockServiceWorker.js', readFileSync(path.join(root, 'public/mockServiceWorker.js')));

  const server = createServer((request, response) => {
    const { pathname } = new URL(request.url ?? '/', 'http://localhost');
    if (pathname.startsWith(apiPrefix)) {
      response.writeHead(501, { 'Content-Type': 'application/json' });
      response.end(JSON.stringify({ message: 'MSW 핸들러가 없는 API' }));
      return;
    }
    const file = files.get(decodeURI(pathname));
    const isAsset = path.extname(pathname) !== '';
    if (!file && isAsset) {
      response.writeHead(404).end();
      return;
    }
    response.writeHead(200, {
      'Content-Type':
        CONTENT_TYPES[file ? path.extname(pathname) : '.html'] ?? 'application/octet-stream',
    });
    response.end(file ?? files.get('/index.html'));
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  return {
    origin: `http://localhost:${(server.address() as AddressInfo).port}`,
    close: () => server.close(),
  };
}
