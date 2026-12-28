export interface Persona {
  name: string;
  /** 배포된 사이트(--url)에서도 쓸지. 로그인 없이 볼 수 있는 역할만 true로 둔다. */
  live?: boolean;
  /** 앱이 뜨기 전에 넣어 둘 저장소 값 */
  localStorage?: Record<string, string>;
  sessionStorage?: Record<string, string>;
  /** 이 API 응답의 `data`에 값을 덮어쓴다. */
  patchResponse?: { path: string; data: Record<string, unknown> };
  /** 탐색할 범위. 앞부분이 같은 경로를 뜻한다. 비우면 전부 본다. */
  include?: string[];
  exclude?: string[];
  /** 이 경로 하나만 본다. */
  only?: string;
}

export interface ExploreConfig {
  /** 이 경로로 시작하는 응답이 400 이상이면 문제로 기록한다. */
  apiPrefix: string;
  /** 외부 로그인으로 나가는 경로. 여기로 가면 탐색을 멈추고, 배포된 사이트에서는 요청을 막는다. */
  loginPaths: string[];
  /** 앱이 에러를 JS 에러나 API 응답으로 드러내지 않고 화면에만 보여 줄 때 찾을 문구. 비워도 된다. */
  errorTexts: string[];
  /** 이 문구가 사라질 때까지 기다리고, 끝까지 남으면 문제로 기록한다. */
  loadingTexts: string[];
  /** 누르지 않을 영역. 개발자 도구 등. */
  ignoreSelector?: string;
  /** 배포된 사이트를 볼 때만 쓰는 값 */
  live: {
    /** 페이지와 API 요청을 합한 수. 이미지와 JS·CSS 파일은 세지 않는다. */
    requestLimit: number;
    /** 기본은 GET만 보낸다. 조회용 POST처럼 보내도 되는 요청을 적는다. 예: `POST /api/search` */
    allow: string[];
    /** GET이지만 서버에 기록이 남아 막을 요청. 예: `GET /api/v1/magazines/*` */
    block: string[];
  };
  personas: Persona[];
}

/** `POST /api/v1/search`, `GET /api/v1/magazines/*` 같은 규칙에 맞는지 본다. `*`는 아무 글자나 뜻한다. */
export function matchesRule(rule: string, method: string, pathname: string) {
  const [ruleMethod, rulePath = ''] = rule.split(' ');
  const pattern = rulePath.replace(/[.+?^${}()|[\]\\]/g, '\\$&').replaceAll('*', '.*');
  return ruleMethod === method && new RegExp(`^${pattern}$`).test(pathname);
}

export function covers({ include, exclude, only }: Persona, pathname: string) {
  if (only) return pathname === only;
  if (exclude?.some((prefix) => pathname.startsWith(prefix))) return false;
  return !include || include.some((prefix) => pathname.startsWith(prefix));
}
