import { readdirSync } from 'node:fs';
import path from 'node:path';

/** src/routes 파일 하나를 주소 패턴으로 바꾼다. `projects/$slug_.edit.tsx` → `/projects/$slug/edit` */
export function toRoutePattern(relativeFile: string) {
  const segments = relativeFile
    .replace(/\.tsx$/, '')
    .split(/[\\/.]/)
    .filter((segment) => segment && segment !== 'index')
    .map((segment) => segment.replace(/_$/, ''));
  return `/${segments.join('/')}`;
}

export function readRoutePatterns(routesDir: string) {
  const files = readdirSync(routesDir, { recursive: true, encoding: 'utf8' });
  const patterns = files
    .filter((file) => file.endsWith('.tsx') && !file.endsWith('.test.tsx'))
    // __root는 레이아웃, `-`로 시작하는 파일은 라우트가 아닌 부속 파일이다.
    .filter((file) => !/^(?:__root|-)/.test(path.basename(file)))
    .map(toRoutePattern);
  return [...new Set(patterns)].sort();
}

/** 실제 주소를 라우트 패턴으로 바꾼다. `/magazines/3` → `/magazines/$magazineId` */
export function matchRoutePattern(pathname: string, patterns: string[]) {
  const target = pathname.split('/').filter(Boolean);
  const matches = patterns.filter((pattern) => {
    const segments = pattern.split('/').filter(Boolean);
    return (
      segments.length === target.length &&
      segments.every((segment, index) => segment.startsWith('$') || segment === target[index])
    );
  });
  // `/projects/new`는 `/projects/$slug`에도 맞으므로 변수 칸이 적은 쪽을 고른다.
  const variableCount = (pattern: string) => pattern.split('$').length;
  return matches.sort((a, b) => variableCount(a) - variableCount(b))[0] ?? pathname;
}
