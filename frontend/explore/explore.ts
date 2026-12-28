import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { parseArgs } from 'node:util';
import { chromium } from 'playwright';
import { buildApp, serveApp } from './app-server.ts';
import config from './explore.config.ts';
import type { ExploreConfig } from './config.ts';
import { crawl } from './crawl.ts';
import { createLiveSite } from './live-site.ts';
import { findResolved, groupFindings, toMarkdown, type Report } from './report.ts';
import { readRoutePatterns } from './routes.ts';

const HELP = `사용법: npm run explore -- [옵션]

  --only <경로>        이 경로로 시작하는 화면만 탐색 (예: --only /community)
  --url <주소>         로컬 대신 배포된 사이트를 비로그인으로 탐색. 쓰기 요청은 보내지 않는다
  --request-limit <수> --url로 볼 때 보낼 최대 요청 수 (기본은 explore.config.ts의 값)
  --time-limit <분>    최대 실행 시간 (기본 60)
  --workers <수>       동시에 띄울 브라우저 탭 수 (기본 4)
  --out <폴더>         보고서를 쌓을 폴더 (기본 explore-reports)
  --skip-build         dist를 다시 만들지 않고 그대로 사용
  --headed             브라우저 창을 띄워서 실행`;

const KEPT_REPORTS = 30;
const REPORT_DIR_PATTERN = /^\d{4}-\d{2}-\d{2}T\d{2}-\d{2}-\d{2}$/;

const { values } = parseArgs({
  options: {
    only: { type: 'string' },
    url: { type: 'string' },
    'request-limit': { type: 'string' },
    'time-limit': { type: 'string', default: '60' },
    workers: { type: 'string', default: '4' },
    out: { type: 'string', default: 'explore-reports' },
    'skip-build': { type: 'boolean', default: false },
    headed: { type: 'boolean', default: false },
    help: { type: 'boolean', default: false },
  },
});

const log = (message: string) => console.log(`[explore] ${message}`);

function toPositive(name: string, value: string) {
  const number = Number(value);
  if (!(number > 0)) throw new Error(`--${name}에는 0보다 큰 수를 넣어야 합니다: ${value}`);
  return number;
}

function listReportDirs(outDir: string) {
  if (!existsSync(outDir)) return [];
  return readdirSync(outDir)
    .filter((name) => REPORT_DIR_PATTERN.test(name))
    .sort();
}

function readPreviousReport(outDir: string) {
  const file = listReportDirs(outDir)
    .map((name) => path.join(outDir, name, 'report.json'))
    .findLast((candidate) => existsSync(candidate));
  return file ? (JSON.parse(readFileSync(file, 'utf8')) as Report) : undefined;
}

async function main() {
  if (values.help) {
    console.log(HELP);
    return;
  }
  const timeLimit = toPositive('time-limit', values['time-limit']);
  const settings: ExploreConfig = values['request-limit']
    ? {
        ...config,
        live: {
          ...config.live,
          requestLimit: toPositive('request-limit', values['request-limit']),
        },
      }
    : config;
  const workers = Math.ceil(toPositive('workers', values.workers));
  const root = path.resolve(import.meta.dirname, '..');
  const outDir = path.resolve(root, values.out, values.url ? new URL(values.url).hostname : '');
  const started = new Date();
  const reportDir = path.join(outDir, started.toISOString().slice(0, 19).replaceAll(':', '-'));
  const previous = readPreviousReport(outDir);
  const routePatterns = readRoutePatterns(path.join(root, 'src/routes'));

  const live = values.url ? createLiveSite(new URL(values.url).origin, settings) : undefined;
  if (!live && !values['skip-build']) {
    log('앱 빌드 중');
    buildApp(root);
  }
  const app = values.url
    ? { origin: new URL(values.url).origin, close: () => undefined }
    : await serveApp(root, settings.apiPrefix);
  const browser = await chromium.launch({
    headless: !values.headed,
    // 외부 주소로는 아무 요청도 나가지 않게 막는다.
    args: [`--host-resolver-rules=MAP * ~NOTFOUND${live ? '' : ' , EXCLUDE localhost'}`],
  });
  try {
    mkdirSync(path.join(reportDir, 'screenshots'), { recursive: true });
    log(`탐색 시작 (라우트 ${routePatterns.length}개, 최대 ${timeLimit}분)`);
    const result = await crawl({
      browser,
      origin: app.origin,
      config: settings,
      routePatterns,
      workers,
      deadline: Date.now() + timeLimit * 60_000,
      screenshotDir: path.join(reportDir, 'screenshots'),
      onProgress: log,
      ...(live ? { installNetwork: live.install, shouldStop: live.isLimited } : {}),
      ...(values.only ? { only: values.only } : {}),
    });
    if (result.stats.screens === 0) {
      throw new Error('화면을 하나도 열지 못했습니다. --only 경로나 빌드를 확인하세요.');
    }

    const finished = new Date();
    const stopReason = live?.isLimited()
      ? `요청 한도 ${settings.live.requestLimit}번에 도달. --request-limit을 늘리세요`
      : result.stats.remaining > 0
        ? `시간 제한 ${timeLimit}분에 도달. --time-limit을 늘리세요`
        : undefined;
    const complete = !values.only && !stopReason;
    const findings = groupFindings(result.occurrences, previous, started.toISOString());
    const report: Report = {
      schemaVersion: 1,
      startedAt: started.toISOString(),
      finishedAt: finished.toISOString(),
      commit: execFileSync('git', ['rev-parse', '--short', 'HEAD'], {
        cwd: root,
        encoding: 'utf8',
      }).trim(),
      complete,
      ...(stopReason ? { stopReason } : {}),
      ...(live ? { live: { url: app.origin, ...live.getSummary() } } : {}),
      stats: { ...result.stats, seconds: Math.round((+finished - +started) / 1000) },
      routes: {
        visited: result.visitedRoutes,
        notVisited: routePatterns.filter((pattern) => !result.visitedRoutes.includes(pattern)),
      },
      repeatButtons: result.repeatButtons,
      findings,
      resolved: findResolved(findings, previous, complete),
    };
    writeFileSync(path.join(reportDir, 'report.json'), JSON.stringify(report, null, 2));
    writeFileSync(path.join(reportDir, 'report.md'), toMarkdown(report));
    for (const old of listReportDirs(outDir).slice(0, -KEPT_REPORTS)) {
      rmSync(path.join(outDir, old), { recursive: true });
    }

    const newCount = findings.filter(({ status }) => status === 'new').length;
    log(
      `화면 ${report.stats.screens}개, 동작 ${report.stats.actions}번, ${report.stats.seconds}초`,
    );
    log(`문제 ${findings.length}건 (새로 나온 것 ${newCount}건)`);
    if (stopReason) log(`⚠️ 일부만 탐색함: ${stopReason} (남은 동작 ${report.stats.remaining}개)`);
    log(`보고서: ${path.join(reportDir, 'report.md')}`);
  } finally {
    await browser.close();
    app.close();
  }
}

// 문제를 찾아도 0으로 끝난다. 1은 탐색기 자체가 실패했다는 뜻이다.
main().catch((error: unknown) => {
  console.error('[explore] 실패:', error instanceof Error ? error.message : error);
  process.exitCode = 1;
});
