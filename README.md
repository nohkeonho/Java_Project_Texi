# java_project_Texi

택시 합승 앱 (JAVA응용프로젝트 PBL). 실행 방법·구조·테스트는 **[Texi/README.md](Texi/README.md)** 를 보세요.

- `Texi/` : Java Swing 앱 (화면 + 서버 A 역할 + 서버 B DB + 매칭 알고리즘 통합). **시연은 이 프로젝트로 합니다.**
- `server-a/` : 서버 A 담당(YunChan Bae)의 Spring Boot STOMP WebSocket 매칭 서버. `feature/backend-a` 브랜치를 커밋 기록과 함께 가져왔습니다. Swing 앱과는 **따로 실행하는 독립 프로젝트**이고, 지금 Swing 앱은 이 서버에 접속하지 않습니다 (이유는 [Texi/README.md](Texi/README.md)의 "계획서와 다르게 구현한 점").
- 루트의 `build.gradle`, `src/` 등 : 서버 A의 예전(1주차) 버전과 이전 GUI 파일. 최신 서버 A는 `server-a/` 입니다.

## 서버 A 실행 (`server-a/`)

- 필요: JDK 21, 인터넷 (처음 실행 때 Gradle과 Spring Boot를 내려받음)
- Eclipse: `File → Import → Gradle → Existing Gradle Project` → 저장소 안의 **`server-a` 폴더** 선택
- 명령줄: `server-a` 폴더에서 Windows는 `gradlew.bat bootRun`, macOS·Linux는 `sh gradlew bootRun`
- 콘솔에 `Tomcat started on port 8080` 과 `Started TaxisharingApplication` 이 나오면 켜진 것입니다.
- 실행되면 `ws://localhost:8080/ws` 로 STOMP 접속을 받습니다.
  - 앱 → 서버: `/pub/match/request`, `/pub/match/cancel`, `/pub/match/status`
  - 서버 → 앱: `/sub/match/{userId}`
- 규칙: 출발 시간 ±15분, 출발지 500m·도착지 1km 이내, 한 요청 1~3명, 한 차 최대 4명, 대기 10분이 지나면 만료(30초마다 확인)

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

