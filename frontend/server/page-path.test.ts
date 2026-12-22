import { toPagePath, toPageUrl } from './page-path';

describe('toPagePath', () => {
  it.each([
    ['/mypage/index.html', '/mypage/'],
    ['/projects/@zzol/intro/index.html', '/projects/@zzol/intro/'],
    ['/index.html', '/'],
  ])('CloudFront 함수가 붙인 /index.html을 뗀다: %s → %s', (input, expected) => {
    expect(toPagePath(input)).toBe(expected);
  });

  it.each([
    '/mypage',
    '/mypage/',
    '/',
    '/main.1a2b3c4d.js',
    '/about/index.htm',
    '/index.html/extra',
  ])('/index.html로 끝나지 않으면 그대로 둔다: %s', (input) => {
    expect(toPagePath(input)).toBe(input);
  });
});

describe('toPageUrl', () => {
  it('쿼리 문자열은 남기고 경로만 바꾼다', () => {
    expect(toPageUrl('/community/index.html?sort=latest')).toBe('/community/?sort=latest');
  });

  it('쿼리 문자열 안의 index.html은 건드리지 않는다', () => {
    expect(toPageUrl('/search?q=/index.html')).toBe('/search?q=/index.html');
  });
});
