# java_project_Texi

택시 합승 앱 (JAVA응용프로젝트 PBL). 실행 방법·구조·테스트는 **[Texi/README.md](Texi/README.md)** 를 보세요.

- `Texi/` : Java Swing 앱 (화면 + 서버 A 역할 + 서버 B DB + 매칭 알고리즘 통합). **시연은 이 프로젝트로 합니다.**
- `server-a/` : 서버 A 담당(YunChan Bae)의 Spring Boot 서버. `feature/backend-a` 브랜치를 커밋 기록과 함께 가져왔고, **Swing 앱이 접속하는 통합 서버**로 연결했습니다 (`/api/...`). 조원의 STOMP WebSocket 매칭(`/ws`)도 그대로 들어 있습니다.
- 루트의 `build.gradle`, `src/` 등 : 서버 A의 예전(1주차) 버전. 최신 서버 A는 `server-a/` 입니다.
- 루트의 `*Panel.java`, `TaxiSharePrototype.java` 등 : GUI 담당이 올린 화면 원본(고정 데이터 버전). 디자인은 `Texi/src/taxi/gui` 에 옮겨 DB·서버와 연결했습니다.
- 루트의 `ScoreBasedMatcher*.java` : 알고리즘 담당 원본. V2 의 동승자 유형 필터·최대 인원·반경 단계 확대는 `Texi/src/taxi/algorithm/ScoreBasedMatcher.java` 에 반영했습니다.
- 브랜치 : **`Final_integration` 이 최종본**이자 저장소의 기본 브랜치입니다. `main` 은 통합 전 각자 올린 파일이 있는 브랜치(PR #8 로 합칠 예정), `integration` 은 이전 통합본 기록입니다.

## 서버 A 실행 (`server-a/`)

서버 A(Spring Boot)는 **통합 앱의 서버**입니다. Swing 앱의 모든 요청(로그인, 호출, 매칭, 평점 ...)이 이 서버를 거쳐 MySQL 로 갑니다.

```
Swing 앱 ──HTTP /api/...──▶ 서버 A (Spring, 8081) ──▶ ApiDispatcher → AppService → MySQL
   ▲                          │
   └──STOMP 푸시 /sub/app/{키}─┘  "매칭이 바뀌었어요" 신호 (같은 매칭의 다른 사람에게, 약 0.1~0.25초)
                              └─ STOMP /ws 의 /pub·/sub/match (조원이 만든 WebSocket 매칭, stomp_test.html 로 확인)
```

- 앱은 로그인하면 서버가 알려 주는 무작위 주소(`/sub/app/{키}`)를 STOMP 로 구독합니다. 신호가 오면 매칭 화면이 바로 새로 읽습니다. 푸시가 끊겨도 폴링(3~5초)으로 계속 동작합니다.
- 같은 아이디로 10분 안에 5번 틀리면 5분 동안 로그인이 잠깁니다.

- 필요: JDK 21, 인터넷 (처음 실행 때 Gradle과 Spring Boot를 내려받음), `Texi/db.properties`
- `server-a/build.gradle` 이 `Texi/src` 코드와 `Texi/lib` 의 MySQL 드라이버를 같이 컴파일합니다. (복사본이 아니라 같은 파일)
- 포트는 **8081** 입니다 (`src/main/resources/application.properties`).

**켜는 법 (둘 중 하나)**

1. 명령 프롬프트: `server-a` 폴더에서 `gradlew.bat bootRun` (macOS·Linux 는 `sh gradlew bootRun`)
   - 실행 폴더가 자동으로 `Texi` 가 되어 `db.properties`·`map.properties` 를 거기서 읽습니다.
2. Eclipse: `File → Import → Gradle → Existing Gradle Project` → **`server-a` 폴더** → `TaxisharingApplication` 우클릭 → `Run As → Java Application`
   - 실행 폴더가 `server-a` 라도 옆의 `../Texi` 에서 설정 파일을 찾습니다. (콘솔에 `[설정] ... 에서 읽습니다`)

콘솔에 `Tomcat started on port 8081` 과 `Started TaxisharingApplication` 이 나오면 켜진 것입니다.

**앱 연결**: `Texi/client.properties` 에 `server.url=http://localhost:8081` 을 적고 `TaxiSharePrototype` 을 실행합니다.

**비상용 서버**: 서버 A 가 켜지지 않으면 `Texi` 프로젝트의 `taxi.server.TaxiServer` (JDK 내장 서버, 8090) 를 켜고 `server.url=http://localhost:8090` 으로 바꾸면 똑같이 동작합니다. 둘 다 같은 `ApiDispatcher` 를 씁니다.

**조원의 STOMP 매칭 기능** (`/ws`, 그대로 동작)
- 앱 → 서버: `/pub/match/request`, `/pub/match/cancel`, `/pub/match/status`, 서버 → 앱: `/sub/match/{userId}`
- 규칙: 출발 시간 ±15분, 출발지 500m·도착지 1km 이내, 한 요청 1~3명, 한 차 최대 4명, 대기 10분이 지나면 만료(30초마다 확인)
- 메모리 대기열로 동작하는 별도 기능이라 Swing 앱의 매칭(DB, 점수 기반)과는 데이터가 섞이지 않습니다.
- **4주차 추가 (`feature/backend-a` → `server-a/` 로 옮김)**
  - `partnerType`: `ANY`(기본) / `SAME_TYPE`(같은 신분끼리만). 신분(학생/일반)은 **회원 DB 의 `member.identity`** 에서 읽습니다 (`DbMemberProfileProvider`).
    아이디 칸에 회원 번호나 이메일(예: `user03@sunmoon.test`)을 넣으면 DB 값을, DB 에 없는 아이디(예: `user1`)는 "일반" 으로 봅니다.
  - `maxPassengers`: 나 포함 택시 전체 희망 인원 2~4명 (Swing 앱의 "동승인원" 과 같은 규칙, 일행 수보다 커야 함). 그룹 인원은 그룹원들의 값 중 가장 작은 값을 넘지 않습니다.
  - 반경 확대: 대기 3분마다 출발지·도착지 허용 반경을 기본값의 2배·3배로 넓힙니다 (최대 2단계).
  - 매칭 결과(`members`)에 동승자의 신분·평균 평점이 함께 실려 옵니다.
  - `GET /api/places?query=...`: 카카오 장소 검색 프록시 (`application.properties` 에 `kakao.rest-api-key=` 를 넣어야 동작, 키는 커밋 금지)

### 사용자 2명으로 확인하기 (`server-a/stomp_test.html`)

서버를 켠 상태에서 `stomp_test.html` 을 브라우저(크롬 등)로 엽니다. 인터넷이 연결돼 있어야 합니다(STOMP 라이브러리를 받아 옴).

| 순서 | 할 일 | 기대 결과 |
|---|---|---|
| 1 | 두 칸 모두 **연결** | 상태: 연결됨 |
| 2 | 사용자 1 **호출** | 사용자 1: 대기중 |
| 3 | 사용자 2 **호출** (기본값: 선문대 정문 근처 → 천안터미널 근처) | 두 칸 모두 매칭됨, 같은 그룹 번호, 총 요금과 1인 요금 표시 |
| 4 | 한쪽에서 **탑승 시작** → **하차 완료** | 두 칸 모두 탑승중 → 완료 |
| 5 | 사용자 2의 출발을 **천안역**으로 바꾸고 둘 다 다시 호출 | 둘 다 대기중 (출발지가 멀어 매칭 안 됨) |
| 6 | 사용자 1 **대기 취소** | 사용자 1: 취소 |
| 7 | 인원 **4** 로 호출 | 오류: 탑승 인원은 1~3명 |
| 8 | 한 명만 호출하고 10분 기다림 | 10분~10분 30초 사이에 만료 |

