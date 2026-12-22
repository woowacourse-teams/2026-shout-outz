// CloudFront 함수는 S3에서 SSG HTML을 찾도록 /mypage를 /mypage/index.html로 바꿉니다.
// S3에 그 파일이 없으면 CloudFront가 같은 요청을 이 서버로 넘기므로, 끝의 /index.html을 떼고
// 원래 페이지 경로(/mypage/)로 라우트를 찾습니다.
const INDEX_HTML_SUFFIX = /\/index\.html$/;

export function toPagePath(pathname: string): string {
  return pathname.replace(INDEX_HTML_SUFFIX, '/');
}

// 쿼리 문자열이 붙은 전체 URL(/mypage/index.html?tab=1)에서도 경로 부분만 바꿉니다.
export function toPageUrl(url: string): string {
  const queryStart = url.indexOf('?');
  if (queryStart === -1) return toPagePath(url);
  return toPagePath(url.slice(0, queryStart)) + url.slice(queryStart);
}
