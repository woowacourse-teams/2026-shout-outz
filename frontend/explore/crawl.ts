import path from 'node:path';
import type { Browser, BrowserContext, ElementHandle, Page } from 'playwright';
import { collectElements, inspectScreen, installHooks, waitForQuietDom } from './page-script.ts';
import { pickCauses, toApiProblem, type Observation, type Occurrence } from './report.ts';
import { matchRoutePattern } from './routes.ts';
import {
  classifyRepeat,
  findActionTarget,
  getSelfChange,
  listActions,
  toScreenKey,
  type Action,
  type ScreenElement,
} from './screen.ts';

/** 데이터가 늘어도 탐색이 끝나도록 두는 한도 */
const LIMITS = {
  /** 재현에 필요한 동작 수 */
  depth: 6,
  /** 역할·라우트 하나에서 볼 화면(모달 등) 수 */
  screensPerRoute: 25,
  /** `/magazines/1`, `/magazines/2`처럼 같은 라우트에서 볼 실제 주소 수 */
  pathsPerRoute: 3,
  /** 같은 라우트의 여러 화면에 나오는 같은 버튼을 누를 횟수 */
  sameAction: 2,
  /** 자신만 바뀌는 버튼(좋아요, +1)을 이어서 누를 횟수 */
  repeatClicks: 5,
};

const STEP_TIMEOUT = 10_000;
const LOADING_TIMEOUT = 8_000;
/** 동작 하나(앞 동작 재현 포함)의 제한 시간. 화면이 무한 루프에 빠져도 탐색기는 넘어간다. */
const TASK_TIMEOUT = 90_000;
const FILL_VALUES: Record<string, string> = {
  email: 'explore@example.com',
  url: 'https://example.com',
  number: '1',
  tel: '01000000000',
  date: '2026-01-01',
};

interface Persona {
  name: string;
  hooks: { guest: boolean; admin: boolean; seen: boolean };
  /** 시작 주소이면서, 이 역할이 돌아다닐 범위 */
  covers: (pathname: string) => boolean;
}

// 같은 화면을 역할마다 반복하지 않도록 관리자와 첫 방문자는 필요한 곳만 본다.
const PERSONAS: Persona[] = [
  {
    name: '로그인 사용자',
    hooks: { guest: false, admin: false, seen: true },
    covers: () => true,
  },
  {
    name: '비로그인 사용자',
    hooks: { guest: true, admin: false, seen: true },
    covers: (pathname) => !pathname.startsWith('/admin'),
  },
  {
    name: '관리자',
    hooks: { guest: false, admin: true, seen: true },
    covers: (pathname) => pathname.startsWith('/admin'),
  },
  {
    name: '첫 방문자',
    hooks: { guest: true, admin: false, seen: false },
    covers: (pathname) => pathname === '/',
  },
];

interface Task {
  persona: Persona;
  /** 처음 여는 주소. 경로와 쿼리만 적는다. */
  url: string;
  /** 주소를 연 뒤 이 화면까지 오는 동작 */
  steps: Action[];
  /** 이 화면에서 새로 해 볼 동작. 없으면 주소만 열어 본다. */
  action?: Action;
}

interface Session {
  page: Page;
  observations: Observation[];
  /** 동작하기 전부터 깨져 있던 상태. 새 동작의 문제로 다시 세지 않는다. */
  brokenBefore: Observation[];
  pendingRequests: Set<unknown>;
}

export interface CrawlOptions {
  browser: Browser;
  origin: string;
  routePatterns: string[];
  only?: string;
  workers: number;
  deadline: number;
  screenshotDir: string;
  onProgress: (message: string) => void;
  /** 운영 사이트를 볼 때 요청을 대신 처리한다. 있으면 로그인이 필요 없는 역할만 탐색한다. */
  installNetwork?: (context: BrowserContext) => Promise<unknown>;
  /** true가 되면 진행 중이던 동작의 결과를 버리고 끝낸다. */
  shouldStop?: () => boolean;
}

export async function crawl(options: CrawlOptions) {
  const { browser, origin, routePatterns, deadline } = options;
  const queue: Task[] = [];
  const visitedKeys = new Set<string>();
  const queuedUrls = new Set<string>();
  const counts = new Map<string, number>();
  const visitedRoutes = new Set<string>();
  const occurrences: Occurrence[] = [];
  const shotKinds = new Set<string>();
  const repeatButtons = new Map<string, { path: string; button: string; behavior: string }>();
  const stats = { screens: 0, actions: 0, externalLinks: 0, notReplayed: 0, notClickable: 0 };

  const toPattern = (pathname: string) => matchRoutePattern(pathname, routePatterns);
  /** 한도 안이면 하나를 쓰고 true를 돌려준다. */
  const take = (key: string, limit: number) => {
    const used = counts.get(key) ?? 0;
    if (used >= limit) return false;
    counts.set(key, used + 1);
    return true;
  };

  function enqueueUrl(persona: Persona, url: URL) {
    const target = url.pathname + url.search;
    const id = `${persona.name} ${target}`;
    if (queuedUrls.has(id) || !persona.covers(url.pathname)) return;
    if (options.only && !url.pathname.startsWith(options.only)) return;
    const pattern = toPattern(url.pathname);
    const pathId = `${persona.name} path ${url.pathname}`;
    if (!counts.has(pathId) && !take(`${persona.name} paths ${pattern}`, LIMITS.pathsPerRoute)) {
      return;
    }
    counts.set(pathId, 1);
    // 같은 경로에서 쿼리만 다른 주소(필터, 검색어)도 무한히 늘 수 있어 함께 막는다.
    if (!take(`${persona.name} urls ${url.pathname}`, LIMITS.screensPerRoute)) return;
    queuedUrls.add(id);
    queue.push({ persona, url: target, steps: [] });
  }

  /** 처음 보는 화면이면 등록하고 그 화면의 동작을 큐에 넣는다. */
  function registerScreen(task: Task, pathname: string, elements: ScreenElement[]) {
    const { persona, url, steps } = task;
    if (!persona.covers(pathname)) return;
    if (options.only && !pathname.startsWith(options.only)) return;
    const key = toScreenKey(persona.name, pathname, elements);
    if (visitedKeys.has(key)) return;
    const pattern = toPattern(pathname);
    if (!take(`${persona.name} screens ${pattern}`, LIMITS.screensPerRoute)) return;
    visitedKeys.add(key);
    visitedRoutes.add(pattern);
    stats.screens += 1;
    if (steps.length >= LIMITS.depth) return;

    for (const action of listActions(elements)) {
      if (action.href !== undefined) {
        const href = new URL(action.href);
        if (href.origin !== origin) {
          stats.externalLinks += 1;
          continue;
        }
        // GNB 링크는 모든 화면에 나온다. 라우트에서 라우트로 가는 이동마다 한 번이면 충분하다.
        if (!take(`${persona.name} link ${pattern} ${toPattern(href.pathname)}`, 1)) {
          enqueueUrl(persona, href);
          continue;
        }
      } else if (
        !take(`${persona.name} action ${pattern} ${action.type} ${action.label}`, LIMITS.sameAction)
      ) {
        continue;
      }
      queue.push({ persona, url, steps, action });
    }
  }

  async function openSession(persona: Persona) {
    const context = await browser.newContext({
      locale: 'ko-KR',
      timezoneId: 'Asia/Seoul',
      serviceWorkers: options.installNetwork ? 'block' : 'allow',
    });
    await options.installNetwork?.(context);
    context.setDefaultTimeout(STEP_TIMEOUT);
    const session: Session = {
      page: await context.newPage(),
      observations: [],
      brokenBefore: [],
      pendingRequests: new Set(),
    };
    const { page, observations, pendingRequests } = session;
    await page.exposeFunction(
      '__exploreCaptured',
      (error: { name: string; message: string; stack: string }) => {
        // 운영에서는 쓰기 요청을 일부러 막으므로 그 실패는 앱 문제가 아니다.
        if (
          options.installNetwork &&
          /^Request failed due to a network error: (?!GET)/.test(error.message)
        )
          return;
        observations.push({
          kind: 'captured-error',
          message: `${error.name}: ${error.message}`,
          stack: error.stack,
        });
      },
    );
    await page.addInitScript(installHooks, persona.hooks);
    context.on('page', (popup) => void popup.close().catch(() => undefined));
    page.on('dialog', (dialog) => void dialog.accept().catch(() => undefined));
    page.on('pageerror', (error) =>
      observations.push({
        kind: 'uncaught-error',
        message: `${error.name}: ${error.message}`,
        ...(error.stack ? { stack: error.stack } : {}),
      }),
    );
    page.on('console', (message) => {
      if (message.type() !== 'error') return;
      // 응답 실패는 아래 response에서 따로 기록하고, 외부 주소는 일부러 막아 두었다.
      if (/Failed to load resource|net::ERR_|\[MSW\]/.test(message.text())) return;
      observations.push({ kind: 'console-error', message: message.text() });
    });
    page.on('request', (request) => pendingRequests.add(request));
    page.on('requestfinished', (request) => pendingRequests.delete(request));
    page.on('requestfailed', (request) => pendingRequests.delete(request));
    page.on('response', (response) => {
      const url = new URL(response.url());
      const status = response.status();
      if (!url.pathname.startsWith('/api/') || status < 400) return;
      observations.push(toApiProblem(response.request().method(), url.pathname, status));
    });
    return { session, close: () => context.close() };
  }

  /** 요청과 화면 변화가 멎을 때까지 기다린다. 로딩 문구가 남아 있으면 더 기다린다. */
  async function settle({ page, pendingRequests }: Session) {
    const until = Date.now() + LOADING_TIMEOUT;
    for (;;) {
      try {
        await page.evaluate(waitForQuietDom, { quietMs: 120, maxMs: 2_000 });
        const { loading } = await page.evaluate(inspectScreen);
        if ((!loading && pendingRequests.size === 0) || Date.now() > until) return;
      } catch (error) {
        // GitHub 로그인처럼 문서가 통째로 바뀌는 이동 중이면 새 문서에서 다시 기다린다.
        if (!/context was destroyed/.test(String(error)) || Date.now() > until) throw error;
        await page.waitForLoadState();
        pendingRequests.clear();
      }
    }
  }

  const readPathname = (page: Page) => new URL(page.url()).pathname;
  const isOutside = (page: Page) =>
    !page.url().startsWith(origin) || readPathname(page).startsWith('/oauth2/');

  async function findBrokenScreen(page: Page) {
    const screen = await page.evaluate(inspectScreen);
    const found: Observation[] = [];
    if (screen.blank) found.push({ kind: 'blank-screen', message: '화면에 아무것도 없음' });
    if (screen.errorText) found.push({ kind: 'error-screen', message: screen.errorText });
    if (screen.loading)
      found.push({ kind: 'stuck-loading', message: '로딩 문구가 계속 남아 있음' });
    return found;
  }

  /** 지금까지 쌓인 문제를 재현 순서와 함께 기록하고 비운다. */
  async function flush(
    { page, observations, brokenBefore }: Session,
    task: Task,
    extraSteps: string[],
  ) {
    const found = observations.splice(0);
    const wasBroken = (message: string) => brokenBefore.some((item) => item.message === message);
    if (isOutside(page)) return;
    found.push(...(await findBrokenScreen(page)).filter(({ message }) => !wasBroken(message)));
    await record(page, task, extraSteps, pickCauses(found));
  }

  async function record(page: Page, task: Task, extraSteps: string[], found: Observation[]) {
    if (options.shouldStop?.()) return;
    const pathname = readPathname(page);
    for (const observation of found) {
      const shotKey = `${observation.kind} ${observation.message}`;
      let screenshot: string | undefined;
      if (!shotKinds.has(shotKey)) {
        shotKinds.add(shotKey);
        const file = `${shotKinds.size}.png`;
        const saved = await page
          .screenshot({ path: path.join(options.screenshotDir, file), timeout: 3_000 })
          .catch(() => undefined);
        if (saved) screenshot = `screenshots/${file}`;
      }
      occurrences.push({
        ...observation,
        persona: task.persona.name,
        path: pathname,
        pathPattern: toPattern(pathname),
        steps: [
          `${task.persona.name}로 \`${task.url}\` 열기`,
          ...task.steps.map(({ display }) => display),
          ...extraSteps,
        ],
        ...(screenshot ? { screenshot } : {}),
      });
    }
  }

  async function getElement(page: Page, index: number) {
    const handle = await page.evaluateHandle((i) => window.__exploreElements?.[i], index);
    return handle.asElement() as ElementHandle<HTMLElement> | null;
  }

  async function perform(session: Session, action: Action) {
    const { page } = session;
    const elements = await page.evaluate(collectElements);
    if (action.type === 'fill') {
      for (const [index, element] of elements.entries()) {
        if (element.kind !== 'input' || element.state !== 'empty') continue;
        const handle = await getElement(page, index);
        const type = (await handle?.getAttribute('type')) ?? '';
        // readonly 입력칸이나 채우는 도중 사라진 칸은 넘어간다.
        await handle
          ?.fill(FILL_VALUES[type] ?? '탐색 테스트', { timeout: 2_000 })
          .catch(() => undefined);
      }
      await settle(session);
      return { elements, index: -1 };
    }
    const index = findActionTarget(elements, action);
    if (index < 0) return undefined;
    const handle = await getElement(page, index);
    if (elements[index]?.kind === 'select') {
      const values = await handle!.evaluate((node) =>
        [...(node as unknown as HTMLSelectElement).options]
          .filter((option) => !option.selected && !option.disabled)
          .map((option) => option.value),
      );
      if (values[0] !== undefined) await handle!.selectOption(values[0]);
    } else {
      await handle!.click({ timeout: 3_000 });
    }
    await settle(session);
    return { elements, index };
  }

  /** 자신만 바뀌는 버튼을 이어서 눌러 종류를 정하고, 마지막에 빠르게 두 번 누른다. */
  async function repeat(
    session: Session,
    task: Task,
    action: Action,
    index: number,
    states: string[],
  ) {
    const { page } = session;
    let behavior = classifyRepeat(states, LIMITS.repeatClicks);
    while (!behavior) {
      const before = await page.evaluate(collectElements);
      const handle = await getElement(page, index);
      if (!handle) return;
      await handle.click({ timeout: 3_000 });
      await settle(session);
      await flush(session, task, [`${action.display} (${states.length}번 연속)`]);
      const after = await page.evaluate(collectElements);
      if (before.length !== after.length) return;
      states.push(`${after[index]!.name}|${after[index]!.state}`);
      behavior = classifyRepeat(states, LIMITS.repeatClicks);
    }
    const pathPattern = toPattern(readPathname(page));
    const button = action.label;
    repeatButtons.set(`${pathPattern} ${button}`, { path: pathPattern, button, behavior });
    if (behavior === 'one-way') return;
    // 앞 요청이 끝나기 전에 다시 눌렀을 때 나는 문제를 본다.
    await page.evaluate(collectElements);
    await (await getElement(page, index))?.dblclick({ timeout: 3_000 });
    await settle(session);
    await flush(session, task, [`${action.display} 뒤 빠르게 두 번 더 누르기`]);
  }

  async function explore(session: Session, task: Task) {
    const { persona, url, steps, action } = task;
    const { page, observations } = session;
    const actionSteps = action ? [action.display] : [];
    await page.goto(origin + url);
    await settle(session);
    if (!action) {
      // `/feeds` → `/community`처럼 다른 주소로 넘겨주는 라우트도 가 본 것으로 센다.
      visitedRoutes.add(toPattern(new URL(url, origin).pathname));
      await flush(session, task, []);
      if (isOutside(page)) return;
      registerScreen(task, readPathname(page), await page.evaluate(collectElements));
      return;
    }
    for (const step of steps) {
      if (await perform(session, step)) continue;
      stats.notReplayed += 1;
      return;
    }
    // 여기까지의 문제는 앞 화면을 볼 때 이미 기록했다.
    observations.length = 0;
    session.brokenBefore = await findBrokenScreen(page);

    const pathBefore = readPathname(page);
    stats.actions += 1;
    const performed = await perform(session, action);
    if (!performed) {
      stats.notReplayed += 1;
      return;
    }
    await flush(session, task, actionSteps);
    if (isOutside(page)) return;

    const after = await page.evaluate(collectElements);
    const pathAfter = readPathname(page);
    if (pathAfter === pathBefore && performed.index >= 0) {
      const change = getSelfChange(performed.elements, after, performed.index);
      if (change) {
        await repeat(session, task, action, performed.index, [change.from, change.to]);
        return;
      }
    }
    registerScreen({ persona, url, steps: [...steps, action] }, pathAfter, after);
    if (pathAfter !== pathBefore) {
      // 주소로 바로 들어왔을 때도 확인하고, 뒤로가기도 눌러 본다.
      enqueueUrl(persona, new URL(page.url()));
      await page.goBack();
      await settle(session);
      await flush(session, task, [...actionSteps, '뒤로가기']);
    }
  }

  async function run(task: Task) {
    const { session, close } = await openSession(task.persona);
    const { page } = session;
    try {
      await withTimeout(explore(session, task), TASK_TIMEOUT);
    } catch (error) {
      if (!(await isResponsive(page))) {
        await record(page, task, task.action ? [task.action.display] : [], [
          { kind: 'unresponsive', message: '화면이 응답하지 않음' },
        ]);
        return;
      }
      // 누르려던 버튼이 움직이거나 사라진 경우는 앱 문제로 보지 않고 수만 센다.
      if (!/elementHandle\.(?:click|dblclick|selectOption)/.test(String(error))) throw error;
      stats.notClickable += 1;
    } finally {
      await withTimeout(close(), 10_000).catch(() => undefined);
    }
  }

  const personas = options.installNetwork ? PERSONAS.filter(({ hooks }) => hooks.guest) : PERSONAS;
  for (const persona of personas) {
    // `--only /community/1102`처럼 상세 주소를 받으면 거기서 바로 시작한다.
    if (options.only) enqueueUrl(persona, new URL(options.only, origin));
    for (const pattern of routePatterns) {
      if (!pattern.includes('$')) enqueueUrl(persona, new URL(pattern, origin));
    }
  }

  let active = 0;
  let failures = 0;
  const work = async () => {
    while (!options.shouldStop?.() && Date.now() < deadline && (queue.length > 0 || active > 0)) {
      const task = queue.shift();
      if (!task) {
        await new Promise((resolve) => setTimeout(resolve, 50));
        continue;
      }
      active += 1;
      try {
        await run(task);
      } catch (error) {
        failures += 1;
        options.onProgress(
          `탐색기 오류 ${task.url} ${task.action?.display ?? ''}: ${String(error)}`,
        );
      } finally {
        active -= 1;
      }
    }
  };
  const progress = setInterval(
    () =>
      options.onProgress(
        `화면 ${stats.screens}개, 동작 ${stats.actions}번, 문제 ${occurrences.length}번, 남은 작업 ${queue.length}개`,
      ),
    15_000,
  );
  await Promise.all(Array.from({ length: options.workers }, work)).finally(() =>
    clearInterval(progress),
  );

  return {
    occurrences,
    repeatButtons: [...repeatButtons.values()],
    visitedRoutes: [...visitedRoutes].sort(),
    stats: { ...stats, explorerFailures: failures, remaining: queue.length },
  };
}

async function withTimeout<T>(promise: Promise<T>, ms: number) {
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<never>((_, reject) => {
    timer = setTimeout(() => reject(new Error(`${ms}ms 안에 끝나지 않음`)), ms);
  });
  // 시간이 지나 버려진 쪽이 나중에 실패해도 프로세스가 죽지 않게 한다.
  promise.catch(() => undefined);
  return Promise.race([promise, timeout]).finally(() => clearTimeout(timer));
}

async function isResponsive(page: Page) {
  return withTimeout(
    page.evaluate(() => true).catch(() => true),
    5_000,
  ).catch(() => false);
}
