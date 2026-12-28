/** 화면에서 누를 수 있는 요소 하나. page-script.ts가 브라우저 안에서 모은다. */
export interface ScreenElement {
  kind: 'button' | 'link' | 'input' | 'select';
  role: string;
  /** 화면에 보이는 이름 그대로. 숫자와 상태가 바뀌면 같이 바뀐다. */
  name: string;
  href?: string;
  /** 눌림·선택·펼침·입력 여부. 예: `pressed=true` */
  state: string;
}

export interface Action {
  type: 'click' | 'fill';
  /** toLabel로 만든 이름. 새로 연 화면에서 같은 요소를 다시 찾을 때 쓴다. */
  label: string;
  href?: string;
  /** 같은 이름의 요소 중 몇 번째인지 */
  nth: number;
  /** 보고서에 적을 이름 */
  display: string;
}

/** `좋아요 12`와 `좋아요 13`, `3분 전`과 `4분 전`을 같은 이름으로 본다. */
export function normalizeText(text: string) {
  return text
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/\d+(?:[.,:]\d+)*/g, '#')
    .slice(0, 80);
}

export function toLabel(element: ScreenElement) {
  return `${element.role}:${normalizeText(element.name)}`;
}

/**
 * 화면 key = 역할 + 경로 + 버튼 목록.
 * - 모달이 열리면 주소는 같아도 누를 수 있는 버튼이 달라져 다른 화면이 된다.
 * - 링크는 데이터 개수에 따라 늘고 줄어 key에서 뺀다(누르기는 한다).
 * - 눌림 여부와 숫자를 빼서, 좋아요를 누를 때마다 새 화면으로 세지 않는다.
 * - 입력칸은 채웠는지까지 본다. 빈 폼과 채운 폼에서 제출 결과가 다르기 때문이다.
 */
export function toScreenKey(persona: string, pathname: string, elements: ScreenElement[]) {
  const labels = elements
    .filter((element) => element.kind !== 'link')
    .map((element) =>
      element.kind === 'input' ? `${toLabel(element)}[${element.state}]` : toLabel(element),
    );
  return `${persona} ${pathname} ${JSON.stringify([...new Set(labels)].sort())}`;
}

export function listActions(elements: ScreenElement[]): Action[] {
  const actions: Action[] = [];
  const seen = new Map<string, number>();
  if (elements.some((element) => element.kind === 'input' && element.state === 'empty')) {
    actions.push({ type: 'fill', label: 'fill', nth: 0, display: '빈 입력칸 모두 채우기' });
  }
  for (const element of elements) {
    if (element.kind === 'input') continue;
    const label = toLabel(element);
    const identity = `${label} ${element.href ?? ''}`;
    const nth = seen.get(identity) ?? 0;
    seen.set(identity, nth + 1);
    // 목록마다 반복되는 같은 이름의 버튼은 첫 번째만 누른다.
    if (nth > 0) continue;
    actions.push({
      type: 'click',
      label,
      nth,
      display: `${element.kind === 'link' ? '링크' : '버튼'} "${element.name.slice(0, 40) || '(이름 없음)'}" 누르기`,
      ...(element.href === undefined ? {} : { href: element.href }),
    });
  }
  return actions;
}

export function findActionTarget(elements: ScreenElement[], action: Action) {
  let nth = 0;
  return elements.findIndex(
    (element) =>
      element.kind !== 'input' &&
      toLabel(element) === action.label &&
      element.href === action.href &&
      nth++ === action.nth,
  );
}

const toSelfState = (element: ScreenElement) => `${element.name}|${element.state}`;

/**
 * 누른 버튼 자신만 바뀌었으면 바뀐 뒤의 상태를, 아니면 undefined를 돌려준다.
 * 좋아요의 `좋아요` → `좋아요 취소`처럼 이름이 바뀌는 경우도 나머지 버튼이 그대로면 여기에 든다.
 */
export function getSelfChange(before: ScreenElement[], after: ScreenElement[], index: number) {
  if (before.length !== after.length) return undefined;
  const othersSame = before.every(
    (element, i) => i === index || toLabel(element) === toLabel(after[i]!),
  );
  const from = toSelfState(before[index]!);
  const to = toSelfState(after[index]!);
  return othersSame && from !== to ? { from, to } : undefined;
}

export type RepeatBehavior = 'toggle' | 'cycle' | 'one-way' | 'counter';

/**
 * 같은 버튼을 계속 눌러 얻은 상태들로 버튼 종류를 정한다. 더 눌러 봐야 하면 undefined.
 * - toggle: A→B→A. 좋아요처럼 한 번 더 누르면 취소된다.
 * - cycle: A→B→C→A. 정렬처럼 여러 값을 돈다.
 * - one-way: A→B→B. 탭이나 라디오처럼 다시 눌러도 그대로다.
 * - counter: 정한 횟수까지 매번 다르다. +1 버튼.
 */
export function classifyRepeat(states: string[], maxClicks: number): RepeatBehavior | undefined {
  const last = states.at(-1);
  if (states.length > 2 && last === states.at(-2)) return 'one-way';
  if (states.length > 2 && last === states[0]) return states.length === 3 ? 'toggle' : 'cycle';
  return states.length - 1 >= maxClicks ? 'counter' : undefined;
}
