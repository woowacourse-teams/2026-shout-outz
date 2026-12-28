# 화면 자동 탐색

화면의 버튼과 링크를 너비 우선(BFS)으로 하나씩 눌러 보며 에러를 모으고 보고서를 만든다.

```bash
npx playwright install chromium   # 처음 한 번
npm run explore                   # 전체 탐색
npm run explore -- --only /community --time-limit 5
npm run explore -- --help
```

## 실행 환경

- `.env`가 없어도 된다. 변수 이름과 기본값은 `.env.example`에서 읽는다.
- `API_ORIGIN`, `POSTHOG_KEY`, `POSTHOG_HOST`, `SENTRY_DSN`은 `.env`나 셸에 값이 있어도 비운다. API는 MSW가 응답하고, localhost가 아닌 주소로는 요청이 나가지 않는다.
- `dist`를 개발용으로 다시 빌드한다. 빌드한 뒤에는 메모리에 올린 파일을 쓴다.

## 탐색 방식

| 항목        | 규칙                                                                                                   |
| ----------- | ------------------------------------------------------------------------------------------------------ |
| 화면 key    | 역할 + 경로 + 누를 수 있는 버튼 목록. 주소가 같아도 모달이 열리면 다른 화면이다.                       |
| key에서 뺌  | 숫자, 눌림 여부, 링크. 좋아요 수나 목록 개수 때문에 화면이 끝없이 늘지 않게 한다.                      |
| 역할        | 로그인 사용자, 비로그인 사용자, 관리자(`/admin`), 첫 방문자(`/`)                                       |
| 동작 하나   | 새 브라우저 저장소로 처음부터 재현한 뒤 버튼을 누른다. 앞에서 누른 좋아요가 다음 결과에 섞이지 않는다. |
| 입력칸      | 빈 칸을 한꺼번에 채우고, 채운 화면을 새 화면으로 본다. 파일 첨부는 하지 않는다.                        |
| 페이지 이동 | 옮겨 간 뒤 뒤로가기를 누르고, 옮겨 간 주소를 직접 열어서도 확인한다.                                   |
| 한도        | 라우트마다 화면 25개·실제 주소 3개, 깊이 6, 같은 버튼 2번. `crawl.ts`의 `LIMITS`에서 바꾼다.           |

버튼을 눌렀을 때 그 버튼만 바뀌면 최대 5번까지 이어서 눌러 종류를 정한다.

| 종류      | 바뀌는 순서   | 예                  |
| --------- | ------------- | ------------------- |
| `toggle`  | A → B → A     | 좋아요, 체크박스    |
| `cycle`   | A → B → C → A | 여러 값을 도는 버튼 |
| `one-way` | A → B → B     | 탭, 라디오          |
| `counter` | 5번 모두 다름 | +1 버튼             |

`one-way`가 아니면 마지막에 빠르게 두 번 더 눌러 요청이 겹칠 때의 문제도 본다.

## 보고서

`explore-reports/<실행 시각>/`에 최근 30개를 남긴다.

- `report.md`: 사람이 읽는 보고서
- `report.json`: 다른 도구가 읽는 보고서. 형식은 `explore/report.ts`의 `Report` 타입이다.
- `screenshots/`: 문제가 처음 나온 화면

`findings`의 주요 필드는 다음과 같다.

| 필드                        | 쓰임                                                                               |
| --------------------------- | ---------------------------------------------------------------------------------- |
| `id`                        | 같은 문제면 날이 바뀌어도 같은 값. 노션이나 이슈에 이미 등록했는지 확인할 때 쓴다. |
| `status`                    | 지난 보고서에 없던 문제면 `new`, 있던 문제면 `known`                               |
| `severity`, `kind`          | 심각도와 문제 종류                                                                 |
| `title`, `message`, `stack` | 카드 제목과 에러 내용                                                              |
| `steps`, `path`, `persona`  | 재현 순서, 문제가 난 주소, 역할                                                    |
| `screenshot`                | 보고서 폴더 기준 이미지 경로                                                       |

`resolved`는 지난번에 있다가 이번에 안 나온 문제다. `complete`가 `false`(시간 초과, `--only`)면 안 본 것인지 고쳐진 것인지 알 수 없어 비워 둔다.

문제를 찾아도 종료 코드는 0이다. 1은 빌드 실패처럼 탐색 자체를 못 했다는 뜻이다.

## 매일 실행하기

탐색 전용으로 저장소를 따로 clone하고 crontab에 등록한다. cron은 nvm을 읽지 않으므로 Node 경로를 직접 적는다.

```cron
PATH=/home/<사용자>/.nvm/versions/node/v24.20.0/bin:/usr/bin:/bin
0 4 * * * cd /home/<사용자>/shout-outz-explore/frontend && git pull --ff-only && npm ci && npx playwright install chromium && npm run explore >> explore.log 2>&1
```

리눅스에서는 처음 한 번 `npx playwright install-deps chromium`으로 브라우저가 쓰는 시스템 라이브러리를 설치한다.

시간이나 요청 한도 때문에 멈추면 실행 로그와 `report.md` 맨 위에 이유와 남은 동작 수가 나온다. `report.json`에서는 `stopReason`이다.

## 배포된 사이트 탐색하기

```bash
npm run explore -- --url https://shout-ou.tz --time-limit 40
```

MSW 대신 실제 서버 데이터로 비로그인 화면을 탐색한다. 보고서는 `explore-reports/<호스트>/`에 따로 쌓인다.

- GET만 보낸다. 버그 제보 등록 같은 쓰기 요청, 로그인, PostHog, Sentry는 브라우저에서 나가기 전에 막는다. 막은 요청은 `report.json`의 `live.blocked`에 남는다.
- 같은 주소는 한 번만 요청한다. 페이지와 API 요청이 10,000번을 넘으면 탐색을 멈추며, `--request-limit`으로 바꿀 수 있다.
- **서버에 기록이 조금 남는다.** 매거진 상세는 조회만 해도 조회수가 오르고, 검색은 검색어가 기록된다.

## 서비스별 설정

우리 서비스에만 맞는 값은 `explore/explore.config.ts`에 모았다. 각 값의 뜻은 `explore/config.ts`의 `ExploreConfig` 타입에 있다.

배포된 사이트에서는 GET만 보내는 것이 기본이고, 예외만 `live`에 적는다.

```ts
live: {
  requestLimit: 10_000,
  allow: ['POST /api/search'], // POST지만 조회만 하는 요청
  block: ['GET /api/v1/magazines/*'], // GET이지만 조회수가 오르는 요청
},
```

`allow`에 적은 요청은 실제로 서버에 간다. 저장하는 요청은 적지 않는다.

`errorTexts`는 비워도 된다. JS 에러와 API 실패는 문구 없이도 찾는다.

## 찾지 못하는 것

- 로컬 탐색에서는 실제 서버의 응답과 서버 렌더에서만 나는 문제. 배포된 사이트를 탐색하면 일부 볼 수 있다.
- 에러 없이 결과만 틀린 문제. 예를 들어 좋아요 수가 잘못 계산돼도 에러가 없으면 지나간다.
- 외부 사이트로 나가는 링크와 GitHub 로그인 이후 화면
