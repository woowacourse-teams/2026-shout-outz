import {
  findResolved,
  groupFindings,
  pickCauses,
  toFindingId,
  type Occurrence,
  type Report,
} from './report.ts';

const occurrence = (overrides: Partial<Occurrence> = {}): Occurrence => ({
  kind: 'uncaught-error',
  message: "TypeError: Cannot read properties of undefined (reading 'title')",
  stack: 'at Card (webpack://shout-outz-frontend/./src/components/Card.tsx?:20:3)',
  persona: '로그인 사용자',
  path: '/magazines/1',
  pathPattern: '/magazines/$magazineId',
  steps: ['열기', '누르기'],
  ...overrides,
});
const previousReport = (findings: Report['findings']) => ({ findings }) as Report;

describe('문제 ID', () => {
  it('줄 번호와 메시지 속 숫자가 달라도 같은 문제로 본다', () => {
    const a = occurrence({ message: 'Error: id 1 없음' });
    const b = occurrence({ message: 'Error: id 27 없음', stack: a.stack!.replace('20:3', '99:1') });
    expect(toFindingId(a)).toBe(toFindingId(b));
  });

  it('메시지가 같아도 난 파일이 다르면 다른 문제로 본다', () => {
    const other = occurrence({ stack: 'at X (webpack://app/./src/pages/NewsPage.tsx?:1:1)' });
    expect(toFindingId(occurrence())).not.toBe(toFindingId(other));
  });
});

it('API 실패로 HTTPError와 오류 화면이 함께 나오면 API 문제만 남긴다', () => {
  const api = { kind: 'server-error', message: 'GET /api/v1/news → 500' } as const;
  expect(
    pickCauses([
      api,
      {
        kind: 'captured-error',
        message:
          'HTTPError: Request failed with status code 500 Internal Server Error: GET http://localhost:5000/api/v1/news',
      },
      { kind: 'error-screen', message: '화면을 불러오지 못했습니다.' },
    ]),
  ).toEqual([api]);
});

it('재시도 뒤에 HTTPError만 늦게 잡혀도 API 문제로 적는다', () => {
  const message =
    'HTTPError: Request failed with status code 404 Not Found: GET http://localhost:5000/api/v1/news/3';
  expect(pickCauses([{ kind: 'captured-error', message, stack: 'at ky' }])).toEqual([
    { kind: 'client-error', message: 'GET /api/v1/news/3 → 404' },
  ]);
});

it('원인을 모르는 오류 화면은 그대로 남긴다', () => {
  const screen = { kind: 'error-screen', message: '화면을 불러오지 못했습니다.' } as const;
  expect(pickCauses([screen])).toEqual([screen]);
});

it('같은 문제는 하나로 묶고 가장 짧은 재현 순서를 남긴다', () => {
  const [finding, ...rest] = groupFindings(
    [occurrence(), occurrence({ steps: ['열기'], pathPattern: '/magazines' })],
    undefined,
    '2026-12-28T00:00:00.000Z',
  );
  expect(rest).toEqual([]);
  expect(finding).toMatchObject({
    status: 'new',
    occurrences: 2,
    steps: ['열기'],
    affectedPaths: ['/magazines/$magazineId', '/magazines'],
  });
});

it('지난 보고서에 있던 문제는 처음 발견한 날짜를 이어받는다', () => {
  const previous = previousReport(groupFindings([occurrence()], undefined, '2026-12-01'));
  expect(groupFindings([occurrence()], previous, '2026-12-28')[0]).toMatchObject({
    status: 'known',
    firstSeenAt: '2026-12-01',
  });
});

it('일부만 탐색했을 때는 안 나온 문제를 해결된 것으로 적지 않는다', () => {
  const previous = previousReport(groupFindings([occurrence()], undefined, '2026-12-01'));
  expect(findResolved([], previous, false)).toEqual([]);
  expect(findResolved([], previous, true)).toHaveLength(1);
});
