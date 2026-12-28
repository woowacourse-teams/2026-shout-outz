import type { BrowserContext, Route } from 'playwright';

const REQUEST_INTERVAL = 150;
const REQUEST_LIMIT = 5_000;

interface SavedResponse {
  status: number;
  headers: Record<string, string>;
  body: Buffer;
}

/** 운영에 보내도 되는 요청인지 판단하고, 안 되면 이유를 돌려준다. */
export function getBlockReason(method: string, url: URL, siteHost: string, resourceType: string) {
  if (method !== 'GET') return `쓰기 요청 ${method}`;
  const isSite = url.hostname === siteHost || url.hostname.endsWith(`.${siteHost}`);
  // 이미지는 다른 저장소에 있을 수 있어 받는다. PostHog·Sentry 등 나머지 외부 주소는 막는다.
  if (!isSite) return resourceType === 'image' ? undefined : `외부 주소 ${url.hostname}`;
  if (/^\/(?:oauth2|login)\//.test(url.pathname)) return '로그인';
  return undefined;
}

/**
 * 브라우저 대신 운영 사이트에서 파일과 API 응답을 받아 온다. 브라우저의 네트워크는 끊겨 있어
 * 여기를 거치지 않은 요청은 나갈 수 없다. 같은 주소는 한 번만 요청하므로 조회수도 한 번만 오른다.
 */
export function createLiveSite(origin: string) {
  const siteHost = new URL(origin).hostname;
  const saved = new Map<string, Promise<SavedResponse>>();
  const blocked = new Map<string, number>();
  const cookies = new Map<string, string>();
  let requests = 0;
  let limited = false;
  let nextSlot = 0;

  async function request(url: string, accept: string): Promise<SavedResponse> {
    if (requests >= REQUEST_LIMIT) {
      limited = true;
      throw new Error('운영 요청 한도를 넘음');
    }
    requests += 1;
    const wait = Math.max(0, nextSlot - Date.now());
    nextSlot = Date.now() + wait + REQUEST_INTERVAL;
    await new Promise((resolve) => setTimeout(resolve, wait));
    const isSite = new URL(url).hostname.endsWith(siteHost);
    const response = await fetch(url, {
      headers: {
        accept,
        origin,
        // 방문자 쿠키를 이어 보내 탐색 전체가 방문자 한 명으로 집계되게 한다.
        ...(isSite ? { cookie: [...cookies].map((pair) => pair.join('=')).join('; ') } : {}),
      },
      signal: AbortSignal.timeout(20_000),
    });
    for (const cookie of isSite ? response.headers.getSetCookie() : []) {
      const [name, ...value] = cookie.split(';')[0]!.split('=');
      cookies.set(name!, value.join('='));
    }
    const headers = Object.fromEntries(response.headers);
    // fetch가 압축을 이미 풀었다.
    for (const name of ['content-encoding', 'content-length', 'transfer-encoding', 'set-cookie']) {
      delete headers[name];
    }
    return { status: response.status, headers, body: Buffer.from(await response.arrayBuffer()) };
  }

  async function handle(route: Route) {
    const { url, method, type, accept } = {
      url: route.request().url(),
      method: route.request().method(),
      type: route.request().resourceType(),
      accept: route.request().headers()['accept'] ?? '*/*',
    };
    const reason = getBlockReason(method, new URL(url), siteHost, type);
    if (reason) {
      const { hostname, pathname } = new URL(url);
      const key = `${reason}: ${hostname}${pathname}`;
      blocked.set(key, (blocked.get(key) ?? 0) + 1);
      return route.abort('blockedbyclient');
    }
    let response = saved.get(url);
    if (!response) {
      response = request(url, accept);
      saved.set(url, response);
      // 일시적인 실패가 끝까지 남지 않게 다음에는 다시 받는다.
      response.then(
        ({ status }) => status >= 500 && saved.delete(url),
        () => saved.delete(url),
      );
    }
    try {
      return await route.fulfill(await response);
    } catch {
      return route.abort('failed').catch(() => undefined);
    }
  }

  return {
    install: (context: BrowserContext) => context.route('**/*', handle),
    /** 한도를 넘으면 모든 요청이 실패해 가짜 문제가 쌓이므로 탐색을 멈춰야 한다. */
    isLimited: () => limited,
    getSummary: () => ({
      requests,
      blocked: Object.fromEntries([...blocked].sort((a, b) => b[1] - a[1])),
    }),
  };
}
