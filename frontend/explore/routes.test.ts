import { matchRoutePattern, toRoutePattern } from './routes.ts';

it.each([
  ['index.tsx', '/'],
  ['magazines/index.tsx', '/magazines'],
  ['projects/$slug_.edit.tsx', '/projects/$slug/edit'],
  ['projects/$slug_.experiences.$cardId.tsx', '/projects/$slug/experiences/$cardId'],
])('%s 파일은 %s 경로가 된다', (file, expected) => {
  expect(toRoutePattern(file)).toBe(expected);
});

it('고정 경로를 변수 경로보다 먼저 고른다', () => {
  const patterns = ['/projects/$slug', '/projects/new'];
  expect(matchRoutePattern('/projects/new', patterns)).toBe('/projects/new');
  expect(matchRoutePattern('/projects/@shout-outz', patterns)).toBe('/projects/$slug');
});
