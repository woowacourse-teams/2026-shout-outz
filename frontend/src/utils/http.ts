import ky, { type Options } from 'ky';
import { getApiOrigin } from '@/utils/auth';

let csrfToken: string | null = null;

export const setCsrfToken = (token: string | null) => {
  csrfToken = token;
};

type RequestTimeout = Pick<Options, 'timeout' | 'totalTimeout'>;

// 비어 있으면 아래 kyInstance의 기본값(timeout 10초, totalTimeout 30초)을 씁니다.
let requestTimeout: RequestTimeout = {};

// SSR 서버처럼 API 응답을 기다리는 동안 HTML 응답도 붙잡고 있는 곳에서 제한 시간을 줄입니다.
// 재시도까지 포함해 ms 안에 끝나도록 timeout과 totalTimeout을 같이 바꿉니다.
export const setRequestTimeout = (ms: number) => {
  requestTimeout = { timeout: ms, totalTimeout: ms };
};

export const getRequestTimeout = (): RequestTimeout => requestTimeout;

const CSRF_HEADER = 'X-CSRF-TOKEN';
const MUTATION_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

const apiOrigin = getApiOrigin();

export const kyInstance = ky.create({
  baseUrl: apiOrigin,
  timeout: 10_000,
  totalTimeout: 30_000,
  credentials: 'include',
  retry: {
    limit: 2,
    methods: ['get'],
  },

  hooks: {
    beforeRequest: [
      ({ request }) => {
        if (!MUTATION_METHODS.has(request.method)) return;
        if (csrfToken) {
          request.headers.set(CSRF_HEADER, csrfToken);
        }
      },
    ],
  },
});
