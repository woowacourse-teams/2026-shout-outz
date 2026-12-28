// 이 파일의 함수는 브라우저 안에서 실행된다. page.evaluate가 함수 본문만 넘기므로 바깥 값을 참조할 수 없다.
import type { ExploreConfig, Persona } from './config.ts';
import type { ScreenElement } from './screen.ts';

declare global {
  interface Window {
    __exploreElements?: Element[];
    __exploreCaptured?: (error: { name: string; message: string; stack: string }) => void;
  }
}

/** 지금 실제로 누를 수 있는 요소만 모은다. 모달 뒤에 가려진 버튼은 빠진다. */
export function collectElements(ignoreSelector?: string): ScreenElement[] {
  const selector = [
    'button',
    'a[href]',
    'input',
    'textarea',
    'select',
    'summary',
    '[contenteditable="true"]',
    ...['button', 'tab', 'menuitem', 'option', 'checkbox', 'radio', 'switch'].map(
      (role) => `[role="${role}"]`,
    ),
  ].join(',');
  const scroll = { x: window.scrollX, y: window.scrollY };
  const found: Element[] = [];
  const result: ScreenElement[] = [];

  for (const element of document.querySelectorAll<HTMLElement>(selector)) {
    if (ignoreSelector && element.closest(ignoreSelector)) continue;
    if (element.matches(':disabled, [aria-disabled="true"], [type="hidden"], [type="file"]')) {
      continue;
    }
    if (!element.checkVisibility({ visibilityProperty: true, opacityProperty: true })) continue;
    element.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'instant' });
    // 줄이 바뀐 링크는 전체 상자의 가운데가 비어 있을 수 있어 첫 줄 상자를 쓴다.
    const box = element.getClientRects()[0];
    if (!box || box.width < 2 || box.height < 2) continue;
    const hit = document.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2);
    if (!hit || !(element.contains(hit) || hit.contains(element) || hit.closest('label'))) continue;

    const tag = element.tagName.toLowerCase();
    const type = element.getAttribute('type') ?? '';
    const isChoice = type === 'checkbox' || type === 'radio';
    const isInput =
      (tag === 'input' && !isChoice && type !== 'submit' && type !== 'button') ||
      tag === 'textarea' ||
      element.isContentEditable;
    const href = tag === 'a' ? (element as HTMLAnchorElement).href : undefined;
    const field = element as HTMLInputElement;
    const label =
      element.getAttribute('aria-label') ||
      field.labels?.[0]?.innerText ||
      (isInput ? '' : element.innerText) ||
      element.getAttribute('placeholder') ||
      element.getAttribute('title') ||
      element.querySelector('img')?.alt ||
      field.name ||
      '';
    // 좋아요 버튼은 aria-label이 고정이고 숫자는 안쪽 글자에만 있어, 상태에 글자도 넣는다.
    const state = isInput
      ? (element.isContentEditable ? element.innerText.trim() : field.value)
        ? 'filled'
        : 'empty'
      : [
          ...['aria-pressed', 'aria-checked', 'aria-selected', 'aria-expanded'].map(
            (name) => `${name}=${element.getAttribute(name) ?? ''}`,
          ),
          isChoice ? `checked=${field.checked}` : '',
          tag === 'select' ? `value=${field.value}` : '',
          element.innerText,
        ].join(';');

    found.push(element);
    result.push({
      kind: isInput ? 'input' : tag === 'select' ? 'select' : href ? 'link' : 'button',
      role: element.getAttribute('role') ?? (isChoice ? type : tag),
      name: label.replace(/\s+/g, ' ').trim(),
      state,
      ...(href ? { href } : {}),
    });
  }
  window.scrollTo({ left: scroll.x, top: scroll.y, behavior: 'instant' });
  window.__exploreElements = found;
  return result;
}

/** 화면 글자·요소가 quietMs 동안 바뀌지 않을 때까지 기다린다. */
export function waitForQuietDom({ quietMs, maxMs }: { quietMs: number; maxMs: number }) {
  return new Promise<void>((resolve) => {
    const finish = () => {
      observer.disconnect();
      clearTimeout(timer);
      clearTimeout(limit);
      resolve();
    };
    let timer = setTimeout(finish, quietMs);
    const limit = setTimeout(finish, maxMs);
    const observer = new MutationObserver(() => {
      clearTimeout(timer);
      timer = setTimeout(finish, quietMs);
    });
    observer.observe(document, { childList: true, subtree: true, characterData: true });
  });
}

/** 화면이 깨졌는지 글자로 확인한다. */
export function inspectScreen({
  errorTexts,
  loadingTexts,
  ignoreSelector,
}: Pick<ExploreConfig, 'errorTexts' | 'loadingTexts' | 'ignoreSelector'>) {
  const main = document.body?.cloneNode(true) as HTMLElement | undefined;
  main
    ?.querySelectorAll(['script', 'style', ignoreSelector].filter(Boolean).join(','))
    .forEach((node) => node.remove());
  const visible = document.body?.innerText ?? '';
  const text = (main?.textContent ?? '').trim();
  return {
    blank: text.length === 0,
    errorText: visible
      .split('\n')
      .map((line) => line.trim())
      // 글 본문에 같은 말이 나올 수 있어 짧은 안내 문구만 본다.
      .find((line) => line.length <= 40 && errorTexts.some((text) => line.includes(text))),
    loading: loadingTexts.some((text) => visible.includes(text)),
  };
}

/**
 * 앱 코드보다 먼저 실행된다. React와 React Query의 에러는 콘솔이 아니라 Sentry.captureException으로만
 * 가므로(ssg/client.tsx), 그 함수를 감싸 에러를 탐색기로 넘긴다. DSN이 비어 있어 Sentry로는 전송되지 않는다.
 */
export function installHooks(persona: Persona) {
  for (const [key, value] of Object.entries(persona.localStorage ?? {})) {
    localStorage.setItem(key, value);
  }
  for (const [key, value] of Object.entries(persona.sessionStorage ?? {})) {
    sessionStorage.setItem(key, value);
  }
  const patch = persona.patchResponse;
  if (patch) {
    const originalFetch = window.fetch;
    window.fetch = async (...args) => {
      const response = await originalFetch(...args);
      const url = args[0] instanceof Request ? args[0].url : String(args[0]);
      if (new URL(url, location.href).pathname !== patch.path) return response;
      const body = await response.json();
      return Response.json({ ...body, data: { ...body.data, ...patch.data } });
    };
  }

  type Client = { captureException: (error: unknown, ...rest: unknown[]) => string };
  type Carrier = Record<string, { defaultCurrentScope?: { getClient(): Client | undefined } }>;
  const timer = setInterval(() => {
    const carrier = (window as unknown as { __SENTRY__?: Carrier }).__SENTRY__;
    const client = carrier?.[String(carrier.version)]?.defaultCurrentScope?.getClient();
    if (!client) return;
    clearInterval(timer);
    const original = client.captureException.bind(client);
    client.captureException = (error, ...rest) => {
      const { name, message, stack } = error instanceof Error ? error : new Error(String(error));
      window.__exploreCaptured?.({ name, message, stack: stack ?? '' });
      return original(error, ...rest);
    };
  }, 5);
}
