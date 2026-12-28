import { createBuildEnv } from './app-server.ts';

it('셸에 실제 값이 있어도 API·PostHog·Sentry 값을 비운다', () => {
  const env = createBuildEnv('API_ORIGIN=\nCURRENT_COHORT=8\n', {
    API_ORIGIN: 'https://api.example.com',
    POSTHOG_KEY: 'phc_real',
    SENTRY_DSN: 'https://sentry.example.com',
    PATH: '/usr/bin',
  });
  expect(env).toMatchObject({
    API_ORIGIN: '',
    POSTHOG_KEY: '',
    SENTRY_DSN: '',
    CURRENT_COHORT: '8',
    PATH: '/usr/bin',
  });
});
