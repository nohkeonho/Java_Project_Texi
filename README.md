# java_project_Texi

택시 합승 앱 (JAVA응용프로젝트 PBL). 실행 방법·구조·테스트는 **[Texi/README.md](Texi/README.md)** 를 보세요.

- `Texi/` : Java Swing 앱 (화면 + 서버 A 역할 + 서버 B DB + 매칭 알고리즘 통합). **시연은 이 프로젝트로 합니다.**
- `server-a/` : 서버 A 담당(YunChan Bae)의 Spring Boot STOMP WebSocket 매칭 서버. `feature/backend-a` 브랜치를 커밋 기록과 함께 가져왔습니다. Swing 앱과는 **따로 실행하는 독립 프로젝트**이고, 지금 Swing 앱은 이 서버에 접속하지 않습니다 (이유는 [Texi/README.md](Texi/README.md)의 "계획서와 다르게 구현한 점").
- 루트의 `build.gradle`, `src/` 등 : 서버 A의 예전(1주차) 버전과 이전 GUI 파일. 최신 서버 A는 `server-a/` 입니다.

## 서버 A 실행 (`server-a/`)

- 필요: JDK 21, 인터넷 (처음 실행 때 Gradle과 Spring Boot를 내려받음)
- Eclipse: `File → Import → Gradle → Existing Gradle Project` → 저장소 안의 **`server-a` 폴더** 선택
- 명령줄: `server-a` 폴더에서 Windows는 `gradlew.bat bootRun`, macOS·Linux는 `sh gradlew bootRun`
- 실행되면 `ws://localhost:8080/ws` 로 STOMP 접속을 받습니다.
  - 앱 → 서버: `/pub/match/request`, `/pub/match/cancel`, `/pub/match/status`
  - 서버 → 앱: `/sub/match/{userId}`

