# 위임 오케스트레이션 설계 — 기본 모드: 서브에이전트 우선

상태: 재설계(기본 모드 변경) / 구현 미착수
기준 코드: `D:/personal/ariel` (앱), 호스트 `hermes` (workspace/agent, tools, tui_gateway)

---

## 0. 이번 재설계에서 바뀐 전제

| 이전 전제 | 확인된 사실 | 결과 |
|---|---|---|
| 잡 레지스트리 RPC를 새로 만들어야 한다 | `subagent.list` / `subagent.tail` / `subagent.steer` / `subagent.interrupt` 가 **이미 공식 API** | 신규 RPC 불필요 |
| 읽기 전용 툴셋을 신설해야 한다 | 세트 단위 절단만 가능(툴 단위 차단 없음). `profiles.configure`가 `enabled_toolsets` 핀 저장 | 신설 없이 핀 설정으로 해결 |
| 승인 경로를 새로 설계해야 한다 | `session.mutate`의 `edit_policy`(`ask`/`workspace_session`/`session`) + server→client `approval` 요청 | 기존 경로 사용 |
| 완전강제는 Hermes 수정이 필요하다 | 위 셋 조합으로 **설정 수준 강제**가 성립 | 경계 안에서 가능 |

ariel `AGENTS.md` 경계(공식 API 불변, 포크·프라이빗 라우트 금지)는 그대로 지킨다.

---

## 1. 모드 (기본 = 서브에이전트 우선)

### 1.1 두 모드의 툴 표면
| | **서브에이전트 우선 (기본)** | 메인 우선 (선택) |
|---|---|---|
| 메인 `enabled_toolsets` | `delegation`, `clarify`, `web`, `skills`, `memory`, `cronjob`, `todo`, `session_search` | 전체 (현재 동작) |
| 메인에서 빠지는 것 | `terminal`, `code_execution`, `file`, `browser`, `computer_use`, `image_gen`, `video_gen` | — |
| 메인 `edit_policy` | `ask` | 현행 유지 |
| 직접 실행 | 불가 (툴 없음) | 가능 |
| 파일 읽기 | 자식에게 시키고 `subagent.tail` / `session.transcript(subagent_id)`로 확인 | `read_file` 직접 |

근거: `terminal`·`code_execution`이 빠지면 실행은 물리적으로 자식만 가능. `file`도 빼는 이유는 read/write가 한 세트라 남기면 쓰기가 다시 열리기 때문. 읽기는 `subagent.tail`(자식 트랜스크립트 마지막 16 KiB)과 `session.transcript`가 대체한다.

### 1.2 두 모드 공통 규칙
- 질문·잡담·짧은 사실 확인은 모드와 무관하게 메인이 답한다(자식 스폰은 작업 요청에만).
- 조사 잡과 쓰기 잡은 같은 자식에 주지 않는다(페이지 인젝션 → 쓰기 경로 차단).
- 비가역 실행(푸시·배포·업로드·삭제)은 자식에게 임의 셸을 주지 않고 **고정 스크립트 실행기**로만.
- 반복 루프(빌드 실패 → 수정 → 재빌드)는 한 자식 안에서 돌린다(스폰 = 시스템 프롬프트 + 툴 스키마 재지불).

### 1.3 잡 단위 (권한·신뢰 경계에서 자른다)
| 잡 | 도구 표면 | 산출물 | 종료 조건 |
|---|---|---|---|
| 수정 | `file` + `terminal` | 변경 파일, 로컬 테스트 exit code | 로컬 통과 |
| 검증 | `terminal` + 읽기 (fresh context) | 같은 명령 재실행 exit code, diff 리뷰 | 독립 통과 |
| 푸시 | 고정 스크립트 1개 | 푸시 SHA | SHA 확인 |

### 1.4 산출물 계약
`artifacts/<job_id>.json` = `{job_id, goal, status, changed_files, commands[{cmd,exit}], sha, open_questions, summary}`. 다음 잡이 읽고 시작하고, 메인은 요약만 컨텍스트에 넣는다.

### 1.5 자식 툴 표면 (잡별)
| 잡 | allowed_toolsets |
|---|---|
| 조사·리뷰 | `web`, `skills` |
| 빌드·테스트 | `terminal`, `file` |
| 수정 적용 | `file`, `terminal`, `skills` |
| 화면 확인 | `browser`, `vision` |

자식은 `delegation`(중첩 불가)·`clarify`·`memory`·`cronjob`을 구조적으로 못 쓴다.

---

## 2. UI (ariel)

- **헤더 제목표시줄** — `subagent.list` 기준 `● N`(실행 수), 입력 대기 있으면 `!`. 탭 = 시트.
- **시트** — 세션 스코프. 행 = 잡 이름 · 상태 · 경과 · `last_tool`. 탭 = 상세(`subagent.tail`), 길게 = 중단(`subagent.interrupt`). 완료분은 `session.transcript`의 `subagent_id` 행이 정본(`tail`은 live 전용).
- **인라인 카드** — 내 입력이 필요한 것만: 승인(`approval` 응답)·자식 질문(`needs_input`). 헤더 `!`는 이 카드로 점프.
- **완료 카드** — `메인 요약(1~3줄)` + `[원문 보기]`(tail 마지막 16 KiB).
- **안전장치** — 서브 우선 모드인데 `subagent.list`가 비고 턴이 끝나면 "위임 없이 종료됨" 한 줄 + 재요청 버튼.
- 잡 목록은 UI 조회용. 모델 프롬프트에 매 턴 넣지 않는다.

---

## 3. 구현 순서

### 3.0 선확인 결과 (코드 근거)
| # | 확인 | 결과 | 근거 |
|---|---|---|---|
| C1 | `subagent.*` 호출 가능성 | **부분** — 구현은 있음: `gateway/session_ancillary.py`가 `subagent.list`/`tail`을 `session:read`, `steer`/`interrupt`를 `session:control`로 서비스. 단 계약 선언(`method(...)`)은 `subagent.steer`만 있어 canonical 클라이언트에서 `list`/`tail`이 계약 검증에 걸릴 수 있음 → **실기 호출 검증 필요** | `session_ancillary.py:24-35,47,73` |
| C2 | 모드 설정 경로 | **실패(직접 경로)** — canonical `config.set`은 display 계열 키만 허용하고 "any other key is invalid_params". `profiles.configure`(enabled_toolsets 핀)는 tui_gateway 레거시 메서드라 Android canonical 경로에서 못 씀 | `gateway/session_tui_config.py:_SESSION_CONTROL_KEYS`, `tui_gateway/methods_profiles.py:387` |
| C3 | `edit_policy=ask`가 쓰기 도구에 적용되나 | **실패** — edit_policy는 ACP 로컬 에디터 경로(`gateway/session_local_editor.py`)에만 적용되고, 에이전트의 `write_file` 도구에는 안 걸림. 즉 메인에 `file`을 주면 승인 없이 쓰기 가능 | `acp_adapter/modes.py` docstring, `session_mutations.py:364` |
| C4 | 자식 스폰 단가 | 미측정 (필요 시 실측 1회) | — |

**C2 결과에 따른 설계 수정**: 모드 전환은 ① Mercury Relay 플러그인 경유(경계 허용: "Mercury-owned host-plugin capabilities permitted") ② 호스트에서 `hermes tools` 수동 설정. 직결 모드에서는 모드 토글을 **읽기 전용(현재 값 표시)**으로 두고 "릴레이 연결 시 변경 가능"으로 안내한다.

**C3 결과에 따른 설계 수정**: 서브 우선 모드에서 `file` 제외 결정은 유지(C3가 그 근거를 강화). 메인 우선 모드의 쓰기 통제는 승인 카드가 아니라 "사용자 모드 선택"에 의존한다는 점을 명시.

### 3.1 앱 트랙 (ariel)
| # | 항목 | 산출물 | 검증 | 상태 |
|---|---|---|---|---|
| A1 | 모드 설정 화면 | `profiles.configure`(enabled_toolsets 핀) + `edit_policy` 호출 | 핀 저장 후 새 세션 툴 목록에 `terminal`·`code_execution` 부재 | 미착수 |
| A2 | 기본값 = 서브 우선 | 프로파일 핀을 기본으로 초기화 | 새 세션 생성 직후 적용 확인 | 미착수 |
| A3 | 헤더 상태 | `delegation.status` 기반 배지(`● N` / `Paused · N`) — `DelegationHeaderBadge` | `DelegationRosterTest`(8건) 통과 | 구현됨 |
| A4 | 잡 시트 | 행 = 목표·상태·경과·중단 버튼 — `SessionDelegationSheet` | 동일 테스트 + 컴파일 | 구현됨 |
| A5 | 잡 상세 | `subagent.tail` 16 KiB 표시 | C1 결과(canonical 계약 선언 없음) 확인 후 | 보류 |
| A6 | 인라인 승인 카드 | `approval` server request 응답 | 승인/거부 후 상태 전이 | 미착수 |
| A7 | 위임 0건 안전장치 | 빈 목록 + 턴 종료 감지 | 재요청 버튼 동작 | 미착수 |
| A8 | 완료 카드 | 메인 요약 + 원문 보기 | 접이식 열림 | 미착수 |

게이트: `./gradlew testDebugUnitTest lintDebug assembleDebug`. 공유 코어를 건드리면 `:shared:mercury-core:check` 추가.

### 3.2 호스트 트랙 (코드 변경 없음)
- 금지: `readonly` 툴셋 신설, 자동 위임 코어 훅, 프라이빗 RPC — 제품 경계 위반.
- 허용: 사용자 프로파일 설정(`enabled_toolsets`, `edit_policy`)을 앱이 공식 RPC로 기록하는 것까지.

---

## 3.3 구현 메모 (이번 작업)

- 변경: `SessionDelegationPanel.kt`(신규, 헤더 배지 + 시트), `SessionDetailScreen`(파라미터·TopAppBar actions·시트), `HermesApp`/`MainActivity`(중단 콜백 배선), shared core `delegation/DelegationRoster.kt`(경과·배지 순수 함수) + 테스트 8건.
- 배지의 근거는 `subagent.list`가 아니라 **앱이 이미 쓰는 `delegation.status`**다(현재 스냅샷에 실려 옴). C1의 `subagent.list` 계약 문제를 우회한다.
- iOS는 이번에 **지연**: 호스트는 macOS가 없어 SwiftUI 화면·테스트를 빌드할 수 없다. shared core 함수는 commonMain이라 iOS에서 바로 쓸 수 있다.
- 로컬 게이트(`testDebugUnitTest`)는 이 머신에서 **선재 실패 8건**(`OfflineCacheRepositoryTest` 6, `RelayFoldersClientTest` 1, `HermesAppTest` 1 — "Open Offline & privacy settings" 문구 변경)으로 red. 이 머신 변경과 무관하며, 판정은 CI(`android-ci.yml`)로 한다.
- 선재 컴파일 실패는 로컬 클론이 origin/main보다 3커밋 뒤처져 있어 생긴 것 — fast-forward 후 해소.

## 4. 남는 위험
1. `file` 제외로 메인이 파일을 직접 못 읽는다 → 읽기는 항상 자식 경유, 지연 발생. "메인 우선" 모드가 탈출구.
2. 자식은 승인·질문을 못 하므로 `needs_input`은 자식 종료 후 메인이 재발급하는 형태(대화 중 정지가 아니라 재시작 비용).
3. `subagent.tail`은 live 전용 — 완료 이력은 `session.transcript`가 정본이라 앱이 두 소스를 합쳐 그려야 한다.
4. 기본값이 강제라서, 툴콜이 약한 모델은 위임 자체를 못 해 "아무것도 못 하는" 상태가 될 수 있다 → A7이 유일한 방어.
