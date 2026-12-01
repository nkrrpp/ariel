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

### D. @멘션 — Codex 형태 (중간)

11. 컴포저에서 `@` 입력 시 호스트 파일/폴더 퍼지 검색 팝업 (`HostFilesRepository` 사용)
12. 선택하면 칩으로 삽입되고, 전송 시 `@file:경로` 로 확장 (`AttachmentPolicy` 규칙 재사용)
13. 파서·정렬·확장 로직은 **shared/mercury-core** 에 둔다 (Android·iOS·Windows가 같은 코드)
14. 범위 결정 필요: 파일/폴더만? 세션 참조(`@session:`)·스킬(`@skill:`)까지?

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

## 4. 결정이 필요한 것

- Windows UI 방식: **Compose Multiplatform**(코어 공유, 추천) vs 다른 스택
- @멘션 범위: 파일/폴더만 vs 세션·스킬까지
- 순서: 위 표 그대로 vs Windows 먼저
