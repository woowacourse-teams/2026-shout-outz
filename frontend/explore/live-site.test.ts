import { getBlockReason } from './live-site.ts';

const check = (method: string, url: string, type = 'fetch') =>
  getBlockReason(method, new URL(url), 'shout-ou.tz', type);

it.each([
  ['POST', 'https://api.shout-ou.tz/api/v1/bug-reports'],
  ['POST', 'https://api.shout-ou.tz/api/v1/projects/@a/views'],
  ['GET', 'https://us.i.posthog.com/array/config.js'],
  ['GET', 'https://api.shout-ou.tz/oauth2/authorization/github'],
  ['GET', 'https://evil-shout-ou.tz/api'],
])('%s %s는 막는다', (method, url) => {
  expect(check(method, url)).toBeDefined();
});

it('조회와 검색, 외부 이미지는 통과시킨다', () => {
  expect(check('GET', 'https://api.shout-ou.tz/api/v1/feeds')).toBeUndefined();
  expect(
    check('GET', 'https://api.shout-ou.tz/api/v1/resources/search?q=탐색 테스트'),
  ).toBeUndefined();
  expect(check('GET', 'https://cdn.example.com/a.png', 'image')).toBeUndefined();
});
