# 계획 — 연결 안정화 · @멘션 · Windows 클라이언트

> 포크: `nkrrpp/mercury` (원본 `unsupportedpastels/mercury`, MIT)
> 이 문서는 "크게 손보기" 전에 무엇을 어떤 순서로 할지 정리한 것이다.
> 코드 변경은 승인 후 시작한다.

---

## 1. 확인한 사실 (근거 포함)

### 1.1 끊었다 붙였다 하는 이유 — 코드에 있음

세션을 열면 연결을 **만들고 바로 닫는다**.

- `HermesConnectionViewModel.kt:3501-3508` — 세션 열 때 `ensureLiveSession(..., closeWhenIdle = true)`
- `:5229-5231` — `resume()` 결과가 `running == false`면 곧바로 `session.close()`

그래서 흐름이 이렇게 된다:

| 시점 | 실제로 하는 일 |
| --- | --- |
| 세션 열기 | `POST /api/auth/ws-ticket` → WS 연결 → `session.resume` → **즉시 close** |
| 메시지 전송 | 다시 ticket → 다시 WS → 다시 resume → `prompt.submit` |

즉 사용자가 보는 "연결됐다 끊겼다"는 UI 버그가 아니라 **설계된 절전 동작**이다. 대가는 매 전송마다 왕복 4회(공인 경로 400ms 기준 약 1.6초)와, 화면에 붙는 "연결 중/끊김" 표시의 반복이다.

### 1.2 @멘션은 서버 계약이 이미 지원

- `AttachmentPolicy.kt:10` — "everything else is a `@file:` ref"
- 즉 프롬프트 본문에 `@file:경로` 를 넣는 것이 **공식 경로**다. 앱에 새 프로토콜을 만들 필요가 없다
- 호스트 파일 목록도 이미 있다: `app/.../files/HostFilesRepository.kt`, `HostFileModels.kt`
- 반면 `@` 자동완성 자체는 **없다**. `shared/.../core/slash`(슬래시 명령)만 있음

### 1.3 Windows는 코어가 이미 재사용 가능

- `shared/mercury-core` = 102개 Kotlin 파일, 타깃은 **android + ios(arm64/sim)** 뿐
- Android UI = 158개 파일 / 2.1MB — 여기에 UI·플랫폼 I/O가 몰려 있음
- 즉 **로직은 이미 공유 구조**이고, Windows는 (a) shared에 `jvm()` 타깃 추가 + (b) 데스크톱 UI 신규 + (c) Ktor 기반 네트워크 이식이면 된다

### 1.4 남아 있는 구멍 (지난번에 보고한 것)

- `message.complete`가 최종 텍스트를 보내면 그 행을 통째로 교체 → 직전 interim 조각이 사라질 수 있음
- iOS `TranscriptReducer.swift`는 여전히 "interim이 앞 문장을 덮어쓰는" 옛 동작 → Android와 갈림
- 이벤트 채널이 `Channel.receiveAsFlow()` = **단일 소비자** → 세션 간 WS 공유가 불가능한 구조

---

## 2. 계획

### A. 연결 수명 정리 — 끊김 제거 (작음, 먼저)

1. 세션을 여는 것만으로 닫지 않는다: 화면에 머무는 동안은 연결을 유지한다 (`closeWhenIdle` 제거 또는 "화면 이탈 시 close"로 이동)
2. 화면을 떠날 때·다른 세션으로 갈 때만 닫는다 (누수 방지)
3. 전송 경로에서 재연결이 사라지므로 왕복 4회 → 1회
4. 검증: 세션 열기→전송→대기 시 로그에 ticket/WS 생성이 1회만 찍히는지

### B. 웹처럼 연결 하나 유지 (중간, A 다음)

5. `eventChannel` 을 브로드캐스트로 바꾼다 (`MutableSharedFlow`), 세션별 필터는 이미 `event.sessionId != runtimeSessionId` 로 존재
6. origin당 연결 1개를 재사용하는 풀 추가 (세션 전환 시 재연결 0회)
7. 릴레이 경로는 지금처럼 세션별 채널 유지 (리스 의미가 다름 — 건드리지 않음)
8. 위험: 이벤트 유실/순서. 수용 기준은 기존 유닛 테스트 통과 + 새 테스트 3개(다중 세션 수신, 순서, 종료 정리)

### C. transcript 잔여 구멍 (작음)

9. `message.complete`가 최종 텍스트를 줄 때, 그 행이 앞서 이어붙인 조각을 갖고 있으면 최종 텍스트에 없는 조각은 **별도 완료 행으로 승격**한다 (조각 보존)
10. 같은 규칙을 iOS 리듀서에도 적용 + Swift 테스트 수정 (macos CI로 검증)

### D. 인용 답글 — "이 문장이 왜?" (중간, 사용성)

파일 멘션이 아니라 **대화 인용**: 에이전트가 한 말의 특정 문장을 집어 그 부분에 질문한다.

11. 응답 문장을 길게 눌러 선택 → 메뉴에 **인용해서 질문**
12. 컴포저 위에 인용 칩(원문 일부 + ✕)이 붙는다
13. 전송 본문은 `> 인용문` 블록 + 질문으로 합성 — 서버 계약 변경 없음
14. 인용 합성 규칙(길이 제한, 줄바꿈, 코드블록 보존, 다중 인용)은 **shared/mercury-core** 에 둔다 → Android·iOS·Windows 동일 동작
15. Compose 선택 콜백이 없으면 1차는 롱프레스 "이 문단 인용"으로 시작하고 선택 기반으로 확장

### E. Windows 클라이언트 (큼)

15. `shared/mercury-core` 에 `jvm()` 타깃 추가 (순수 로직이라 먼저 컴파일 통과 확인)
16. 네트워크 계층(JSON-RPC over WS, ticket 발급)을 shared로 올려 Android·Windows 공용으로
17. Compose Multiplatform 데스크톱 앱 신규: 세션 목록 → 대화 → 컴포저(멘션 포함) → 승인/클라리파이
18. 2단계: 첨부·아티팩트·프로세스, 3단계: 릴레이·보이스
19. 배포: MSIX 또는 단일 exe + 자동업데이트 (Cursor Portal과 같은 방식 재사용 가능)

### F. 흩어짐 방지 원칙

20. UI에 있는 판단 로직(정책·정렬·포맷)은 발견 즉시 shared로 올린다. 리팩터 목록은 B~D 작업 중 함께 정리
21. 새 기능은 shared에 먼저 추가하고 UI는 표시만 하게 만든다

---

## 3. 순서 제안

| 단계 | 내용 | 규모 | 효과 |
| --- | --- | --- | --- |
| 1 | A (끊김 제거) | 작음 | 체감 즉시 |
| 2 | D (멘션) | 중간 | 매일 쓰는 손맛 |
| 3 | B (단일 WS) | 중간 | 세션 전환 지연 제거 |
| 4 | C (transcript 잔여) | 작음 | 문장 사라짐 완전 해결 |
| 5 | E (Windows) | 큼 | 플랫폼 확장 |

## 4. 확정된 결정

- Windows UI: **Compose Multiplatform** — shared 코어 그대로 재사용
- "멘션": 파일 참조가 아니라 **대화 인용 답글** (문장을 집어 그 부분에 질문)
- 순서: **속도 · 안정성 · 사용성 먼저**, Windows는 그 다음

진행 순서(확정):

| 순서 | 항목 | 상태 |
| --- | --- | --- |
| 1 | 전송 시 말풍선 지연 제거 (`process.list` 비동기화) | 완료 |
| 2 | 세션 열었다고 연결 닫지 않기 (끊김 제거) | 검증 중 |
| 3 | 인용 답글 | 대기 |
| 4 | transcript 잔여 구멍 (complete가 조각 대체) | 대기 |
| 5 | 웹식 단일 WS (세션 전환 재연결 0) | 대기 |
| 6 | iOS 리듀서 동기화 | 대기 |
| 7 | Windows 클라이언트 (Compose MP) | 대기 |
