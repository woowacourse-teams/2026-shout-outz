import { getBlockReason } from './live-site.ts';

const check = (method: string, url: string, type = 'fetch', rules = {}) =>
  getBlockReason({ method, url: new URL(url), type }, 'shout-ou.tz', {
    loginPaths: ['/oauth2/'],
    live: { requestLimit: 1, allow: [], block: [], ...rules },
  });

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

it('설정한 POST는 보내고, 설정한 GET은 막는다', () => {
  const rules = { allow: ['POST /api/search'], block: ['GET /api/magazines/*'] };
  expect(check('POST', 'https://api.shout-ou.tz/api/search', 'fetch', rules)).toBeUndefined();
  expect(check('POST', 'https://api.shout-ou.tz/api/posts', 'fetch', rules)).toBeDefined();
  expect(check('GET', 'https://api.shout-ou.tz/api/magazines/1', 'fetch', rules)).toBeDefined();
  // 허용 규칙은 우리 사이트에만 적용한다.
  expect(check('POST', 'https://other.com/api/search', 'fetch', rules)).toBeDefined();
});
