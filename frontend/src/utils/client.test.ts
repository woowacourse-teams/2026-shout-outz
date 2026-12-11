import { httpClient } from '@/utils/client';
import { kyInstance, setRequestTimeout } from '@/utils/http';

jest.mock('@/utils/http', () => {
  const actual = jest.requireActual('@/utils/http');
  return { ...actual, kyInstance: jest.fn() };
});

const successResponse = () =>
  new Response(JSON.stringify({ status: 'success', data: {} }), {
    headers: { 'content-type': 'application/json' },
  });

beforeEach(() => {
  jest.mocked(kyInstance).mockResolvedValue(successResponse());
});

test('제한 시간을 정하면 모든 요청에 timeout과 totalTimeout을 함께 건다', async () => {
  setRequestTimeout(3_000);

  await httpClient('/api/v1/feeds/1', { method: 'get' });

  expect(kyInstance).toHaveBeenCalledWith(
    '/api/v1/feeds/1',
    expect.objectContaining({ method: 'get', timeout: 3_000, totalTimeout: 3_000 }),
  );
});

test('요청에서 직접 정한 제한 시간이 있으면 그 값을 우선한다', async () => {
  setRequestTimeout(3_000);

  await httpClient('/api/v1/admin/job-postings/extractions', {
    method: 'post',
    timeout: 60_000,
    totalTimeout: 60_000,
  });

  expect(kyInstance).toHaveBeenCalledWith(
    '/api/v1/admin/job-postings/extractions',
    expect.objectContaining({ timeout: 60_000, totalTimeout: 60_000 }),
  );
});
