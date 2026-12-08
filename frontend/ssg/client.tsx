import { createRoot, hydrateRoot } from 'react-dom/client';
import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query';
import { hydrate } from '@tanstack/react-router/ssr/client';
import '@/styles/index.css';
import { Document } from '@/Document';
import { getApiOrigin } from '@/utils/auth';
import { App } from '@/App';
import { createAppRouter } from './router';
import { getMountMode, hasServerRenderedMarkup, readHydrationState } from './hydration-state';
import { hydrateServerQueries } from './query-state';
import { analytics } from '@/utils/analytics';
import { connectRouterPageViews } from '@/utils/analytics/connect';
import * as Sentry from '@sentry/react';

const queryClient = new QueryClient({
  queryCache: new QueryCache({ onError: (error) => Sentry.captureException(error) }),
  mutationCache: new MutationCache({ onError: (error) => Sentry.captureException(error) }),
});
const router = createAppRouter(queryClient);
const apiOrigin = getApiOrigin();

Sentry.init({
  dsn: process.env.NODE_ENV === 'production' ? process.env.SENTRY_DSN || undefined : undefined,
  environment: process.env.SENTRY_ENVIRONMENT,
  release: process.env.SENTRY_RELEASE || undefined,
  integrations: [Sentry.browserTracingIntegration()],
  // Tracing
  tracesSampleRate: 1.0, //  Capture 100% of the transactions
  ...(apiOrigin ? { tracePropagationTargets: [apiOrigin] } : {}),
});

const errorHandlers = {
  onUncaughtError: Sentry.reactErrorHandler(),
  onCaughtError: Sentry.reactErrorHandler(),
  onRecoverableError: Sentry.reactErrorHandler(),
};

// document 자체가 React Root입니다. render.tsx가 그리는 트리와 정확히 같은
// <Document><App/></Document>를 그리고, 이 문서가 실제로 프리렌더됐는지에 따라 마운트 방식만
// 갈립니다(App은 이 분기를 모릅니다 - src/App.tsx 참고).
async function bootstrap() {
  // API_ORIGIN을 지정하면 실제 서버에 붙는다는 뜻이라 목을 띄우지 않는다.
  // .env의 API_ORIGIN을 비워 두면(기본값) 지금까지처럼 MSW가 모든 요청을 가로챈다.
  if (process.env.NODE_ENV === 'development' && !getApiOrigin()) {
    const { worker } = await import('@/mocks/browser');
    await worker.start({ onUnhandledRequest: 'bypass' });
  }
  // 라우터가 첫 경로를 해석하는 렌더보다 먼저 연결해야 최초 진입도 페이지뷰로 잡히기 때문에 순서 주의해야 함
  connectRouterPageViews(router, analytics);

  const routerHydrationState = await readHydrationState();
  const tree = (
    <Document>
      <App router={router} queryClient={queryClient} />
    </Document>
  );

  const mode = getMountMode(Boolean(routerHydrationState), hasServerRenderedMarkup());
  if (mode === 'render-without-hydration-state') {
    // 서버가 그린 HTML을 버리고 새로 그립니다. 에러 없이 화면은 정상이라, 스트림이 $_TSR 전에 끊기는 등
    // 서버 렌더가 무력화된 것을 알 수 있도록 기록합니다.
    Sentry.captureMessage('서버 렌더 HTML에 하이드레이션 데이터($_TSR)가 없어 새로 그립니다.', {
      level: 'warning',
      tags: { render: 'hydration-skipped' },
      extra: { path: window.location.pathname },
    });
  }
  if (!routerHydrationState) {
    // $_TSR이 없는 순수 CSR(dev 서버 등)에서는 하이드레이션 없이 새로 그립니다.
    createRoot(document, errorHandlers).render(tree);
    return;
  }

  // Router 매치 상태와 React Query 캐시를 복원한 뒤 React 트리를 하이드레이트합니다.
  await hydrate(router).finally(() => routerHydrationState.h());
  // 서버 렌더 중에 받은 쿼리는 $_TSR이 아니라 스트림 끝의 스크립트로 옵니다(server/render.tsx).
  hydrateServerQueries(queryClient, window.__SSR_QUERY_STATE__);
  hydrateRoot(document, tree, errorHandlers);
}

void bootstrap();
