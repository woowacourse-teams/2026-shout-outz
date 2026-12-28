import {
  classifyRepeat,
  findActionTarget,
  getSelfChange,
  listActions,
  toScreenKey,
  type ScreenElement,
} from './screen.ts';

const button = (name: string, state = ''): ScreenElement => ({
  kind: 'button',
  role: 'button',
  name,
  state,
});
const link = (name: string, href: string): ScreenElement => ({
  kind: 'link',
  role: 'a',
  name,
  state: '',
  href,
});
const input = (name: string, state: 'empty' | 'filled'): ScreenElement => ({
  kind: 'input',
  role: 'input',
  name,
  state,
});
const keyOf = (elements: ScreenElement[]) => toScreenKey('로그인 사용자', '/community', elements);

describe('화면 key', () => {
  it('주소가 같아도 모달이 열려 버튼이 달라지면 다른 화면으로 본다', () => {
    expect(keyOf([button('질문하기')])).not.toBe(keyOf([button('취소'), button('등록')]));
  });

  it('좋아요 수와 눌림 여부만 바뀌면 같은 화면으로 본다', () => {
    expect(keyOf([button('좋아요 12', 'pressed=false')])).toBe(
      keyOf([button('좋아요 13', 'pressed=true')]),
    );
  });

  it('목록 개수나 링크만 달라지면 같은 화면으로 본다', () => {
    expect(keyOf([button('더보기')])).toBe(
      keyOf([button('더보기'), button('더보기'), link('새 글', '/community/3')]),
    );
  });

  it('빈 폼과 채운 폼은 다른 화면으로 본다', () => {
    expect(keyOf([input('제목', 'empty')])).not.toBe(keyOf([input('제목', 'filled')]));
  });
});

describe('동작 목록', () => {
  it('같은 이름의 버튼은 하나만, 빈 입력칸은 한꺼번에 채우는 동작 하나로 만든다', () => {
    const actions = listActions([
      input('제목', 'empty'),
      input('본문', 'empty'),
      button('좋아요 1'),
      button('좋아요 2'),
    ]);
    expect(actions.map(({ type, label }) => [type, label])).toEqual([
      ['fill', 'fill'],
      ['click', 'button:좋아요 #'],
    ]);
  });

  it('다시 연 화면에서 숫자가 달라져도 같은 버튼을 찾는다', () => {
    const [action] = listActions([button('좋아요 1')]);
    expect(findActionTarget([button('검색'), button('좋아요 9')], action!)).toBe(1);
  });
});

describe('자신만 바뀌는 버튼', () => {
  it('이름이 `좋아요 취소`로 바뀌어도 나머지가 그대로면 자신만 바뀐 것으로 본다', () => {
    const before = [button('검색'), button('좋아요')];
    const after = [button('검색'), button('좋아요 취소')];
    expect(getSelfChange(before, after, 1)).toEqual({ from: '좋아요|', to: '좋아요 취소|' });
  });

  it('다른 버튼이 생기면 새 화면이므로 해당하지 않는다', () => {
    const before = [button('메뉴', 'expanded=false')];
    const after = [button('메뉴', 'expanded=true'), button('로그아웃')];
    expect(getSelfChange(before, after, 0)).toBeUndefined();
  });

  it.each([
    [['A', 'B'], undefined],
    [['A', 'B', 'A'], 'toggle'],
    [['A', 'B', 'C', 'A'], 'cycle'],
    [['A', 'B', 'B'], 'one-way'],
    [['0', '1', '2', '3', '4', '5'], 'counter'],
  ])('%j 순서로 바뀌면 %s로 본다', (states, expected) => {
    expect(classifyRepeat(states, 5)).toBe(expected);
  });
});
