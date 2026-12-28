import type { ExploreConfig } from './config.ts';

// 우리 서비스에 맞춘 값은 모두 여기에 둔다. 다른 서비스에서 쓰려면 이 파일을 바꾼다.
export default {
  apiPrefix: '/api/',
  loginPaths: ['/oauth2/'],
  // JS 에러와 API 실패로 충분히 잡히고, 문구로 찾으면 글 본문을 에러로 착각할 수 있어 비워 둔다.
  errorTexts: [],
  loadingTexts: ['불러오는 중', '확인하는 중'],
  ignoreSelector: '.TanStackRouterDevtools',

  live: {
    requestLimit: 10_000,
    allow: [],
    block: [],
  },

  // 같은 화면을 역할마다 반복하지 않도록 관리자와 첫 방문자는 필요한 곳만 본다.
  personas: [
    {
      name: '로그인 사용자',
      localStorage: { 'shoutoutz:about-guide-seen': 'true' },
    },
    {
      name: '비로그인 사용자',
      live: true,
      localStorage: { 'shoutoutz:about-guide-seen': 'true' },
      sessionStorage: { 'shoutoutz:mock-logged-out': 'true' },
      exclude: ['/admin'],
    },
    {
      name: '관리자',
      localStorage: { 'shoutoutz:about-guide-seen': 'true' },
      // 목 세션은 role이 USER라, 관리자 화면을 보려고 응답의 role만 바꾼다.
      patchResponse: { path: '/api/v1/auth/session', data: { role: 'ADMIN' } },
      include: ['/admin'],
    },
    {
      name: '첫 방문자',
      live: true,
      sessionStorage: { 'shoutoutz:mock-logged-out': 'true' },
      only: '/',
    },
  ],
} satisfies ExploreConfig;
