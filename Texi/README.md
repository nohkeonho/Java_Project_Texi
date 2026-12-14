# Texi - 택시 합승 앱 (Java Swing + MySQL)

선문대학교 주변에서 같은 방향으로 가는 사람끼리 택시를 나눠 타는 앱입니다.
JAVA응용프로젝트(PBL) 결과물이며, **Swing 화면 · 서버 A 역할 · 서버 B(DB) · 매칭 알고리즘**을 이 `Texi` 프로젝트 하나에 통합했습니다.

- 같은 목적지, **같은 성별끼리만** 합승 (정원 4명)
- **학생/일반 조건**: 회원가입 때 신분(학생/일반)을 고르고, 호출할 때 "동승자 유형"(상관없음/학생/일반)을 고르면 **서로의 조건을 모두 만족하는 사람끼리만** 매칭
- **탑승 선호**: 호출할 때 성향(상관없어요/조용히/대화)을 고르면 매칭 결과 화면에서 동승자에게 보여 줌 (매칭 조건은 아님)
- 점수 기반 매칭: 경로 겹침 40 + 우회 30 + 대기 20 + 평점 10
- 카카오 지도 API(선택): 장소 검색, 지도 이미지, 실제 도로 거리, 지도 위 경로 선
- 신고 누적(서로 다른 3명) 시 이용 정지, 베이지안 평균 평점

---

## 목차

1. [준비물](#1-준비물)
2. [처음 설정하기 (PC마다 한 번)](#2-처음-설정하기-pc마다-한-번)
3. [실행하기](#3-실행하기)
4. [테스트 회원 (시드 데이터)](#4-테스트-회원-시드-데이터)
5. [테스트 실행하기](#5-테스트-실행하기)
6. [성능 비교 (규칙 기반 vs 점수 기반)](#6-성능-비교-규칙-기반-vs-점수-기반)
7. [카카오 지도 API 설정 (선택)](#7-카카오-지도-api-설정-선택)
8. [사용자 테스트 데이터 비식별 처리](#8-사용자-테스트-데이터-비식별-처리)
9. [코드 구조](#9-코드-구조)
10. [자주 나는 오류](#10-자주-나는-오류)

---

## 1. 준비물

| 항목 | 버전 | 비고 |
|---|---|---|
| JDK | **17 이상** (팀 기준 21) | `java.net.http`, `List.copyOf` 등을 사용 |
| MySQL | **8.0.16 이상** | CHECK 제약을 쓰기 때문 |
| Eclipse | 2023 이후 버전 | Git 연동(EGit) 기본 포함 |
| MySQL JDBC 드라이버 | `lib/mysql-connector-j-26.10.0.jar` | 저장소에 포함 |

PC 시간대가 **한국 시간(KST)** 이어야 합니다. (MySQL 서버 시간과 자바 시간이 다르면 매칭 후보가 안 나옵니다 → [10번](#10-자주-나는-오류))

---

## 2. 처음 설정하기 (PC마다 한 번)

### 2-1. 저장소 받기

Eclipse 에서 `File → Import → Git → Projects from Git → Clone URI`
- URI: `https://github.com/nohkeonho/Java_Project_Texi.git`
- 브랜치: **`Final_integration`** (최종 통합본, 저장소 기본 브랜치. 이전 통합본 `integration` 은 기록용으로 그대로 둡니다)
- 마지막 화면에서 **Import as general project** 를 고르지 말고 그냥 Cancel 해도 됩니다. (2-2 에서 자바 프로젝트로 따로 엽니다)

> 이미 받아 둔 경우: 저장소 프로젝트 우클릭 → `Team → Pull`.
> 다른 브랜치를 쓰고 있었다면 `Team → Fetch from Upstream` 후 `Team → Switch To → Final_integration` (목록에 없으면 `Other... → Remote Tracking → origin/Final_integration → Check Out as New Local Branch`).

### 2-2. `Texi` 폴더를 자바 프로젝트로 열기

저장소 루트와 `server-a/` 는 서버 A(Spring/Gradle) 프로젝트라서, **`Texi` 폴더만 따로** 자바 프로젝트로 엽니다.

1. `File → New → Java Project`
2. Project name: `Texi` (또는 원하는 이름)
3. **Use default location 체크 해제** → Browse → 저장소 안의 **`Texi` 폴더** 선택
   (저장소 위치는 저장소 프로젝트 우클릭 → Properties → Resource → Location 에서 확인)
4. JRE: JavaSE-17 이상 → Next
5. **Libraries** 탭 → Classpath → `Add JARs...` → `Texi/lib/mysql-connector-j-26.10.0.jar`
6. Finish. **`module-info.java` 를 만들지 물어보면 `Don't Create`**
   (실수로 만들어졌다면 `src/module-info.java` 를 지우고 `Project → Clean`)

성공하면 Package Explorer 에서 `src` 아래가 `taxi.gui`, `taxi.app` 처럼 **점으로 이어진 패키지**로 보입니다.
`taxi > gui` 처럼 노란 폴더로 보이면 소스 폴더로 인식되지 않은 것입니다. ([10번](#10-자주-나는-오류))

### 2-3. DB 만들기 (시드 데이터 넣기)

**`integration_seed.sql` 하나만 실행**하면 DB·테이블·테스트 데이터가 모두 만들어집니다.

MySQL Command Line Client 에서 저장소의 파일을 **전체 경로**로 실행합니다. (복사본을 만들지 않으므로 Pull 만 하면 항상 최신)
```
source C:/Users/사용자이름/git/Java_Project_Texi/Texi/integration_seed.sql
```
- 예) Windows 사용자 이름이 `shrjs` 이면 `source C:/Users/shrjs/git/Java_Project_Texi/Texi/integration_seed.sql`
- 내 PC 의 경로 확인: Eclipse 에서 `Texi` 프로젝트 우클릭 → `Properties → Resource → Location` 에 나온 경로 뒤에 `/integration_seed.sql`
- 경로의 `\` 는 모두 `/` 로 바꾸고, **따옴표로 감싸지 않습니다.** 끝에 `;` 는 붙이지 않아도 됩니다.
- 프롬프트가 `mysql>` 가 아니라 `->` 이면 앞 명령이 덜 끝난 것 → `\c` 입력 후 다시
- MySQL Workbench 를 쓰면 파일을 열고 전체 실행(⚡)

> ⚠ 이 파일은 `taxi_share` DB 를 **통째로 지우고 다시 만듭니다.**
> 시간 값이 "실행한 시각 기준"이라 대기 중 요청은 **실행 후 약 6시간만 유효**합니다. 테스트·시연 **직전에** 실행하세요.

<details>
<summary>시드 없이 빈 DB 로 시작하려면 (팀원 개발용)</summary>

`schema.sql` 실행 후 마이그레이션을 이 순서로 실행합니다.
`consent_migration.sql` → `ride_migration.sql` → `gender_migration.sql` → `ride_style_migration.sql` → `week4_migration.sql` → `identity_migration.sql`
(`ride_style_migration.sql` 은 여러 번 실행해도 괜찮습니다. `week4_migration.sql`·`identity_migration.sql` 은 **한 번만** 실행하고, `integration_seed.sql` 을 넣었다면 실행하지 않습니다)
</details>

### 2-4. 설정 파일 만들기

| 파일 | 만드는 법 | 필수 |
|---|---|---|
| `db.properties` | `db.properties.example` 복사 → `db.password=` 에 본인 MySQL 비밀번호 | **필수** |
| `map.properties` | `map.properties.example` 복사 → `kakao.rest.key=` 에 카카오 REST API 키 ([7번](#7-카카오-지도-api-설정-선택)) | 선택 |
| `client.properties` | `client.properties.example` 복사 → `server.url=` 에 서버 주소 ([3번](#3-실행하기)) | 서버 모드에서 필수 |
| `server.properties` | `server.properties.example` 복사 → TaxiServer(비상용) 포트를 바꿀 때만 | 선택 (기본 8090) |

- 모두 **`Texi` 폴더**(이 README 와 같은 위치)에 둡니다. 프로그램은 실행하는 폴더에서 찾습니다.
- 비밀번호·키·PC마다 다른 주소가 들어 있어서 `.gitignore` 로 제외되어 있습니다. **절대 커밋하지 마세요.**
- 서버 모드에서는 `db.properties` 가 **서버 PC 에만** 있으면 됩니다. 앱만 실행하는 PC 에는 `client.properties` 만 두세요.
- `map.properties` 가 없으면 지도 API 없이 동작합니다. (등록된 장소 7곳 + 직선거리 x 1.25 + 그림 지도)

### 2-5. 연결 확인

`taxi/DbSmokeTest.java` 우클릭 → `Run As → Java Application` → `연결 성공! DB: taxi_share`

---

## 3. 실행하기

실행 방법은 두 가지입니다. **시연·사용자 테스트는 서버 모드를 씁니다.**

```
서버 모드 (3계층):  앱(Swing) ──HTTP──▶ 서버 A (Spring) 또는 TaxiServer ──JDBC──▶ MySQL   ← 앱에 DB 비밀번호가 없음
직접 모드 (2계층):  앱(Swing) ─────────────JDBC─────────────▶ MySQL     ← 서버에 문제가 있을 때 비상용
```

### 서버 모드 (기본)

1. **서버 켜기** (둘 중 하나, 앱 입장에서는 똑같이 동작)
   - **서버 A (Spring, 기본)**: 저장소 루트 README 의 "서버 A 실행" 대로 켭니다. 주소 `http://localhost:8081`
   - **TaxiServer (JDK 내장, 비상용)**: `taxi.server.TaxiServer` 우클릭 → `Run As → Java Application` → 콘솔에 `서버 시작` 이 나오면 됩니다. 주소 `http://localhost:8090`
   - 서버 창은 켜 둡니다.
   - 서버 PC 의 `Texi` 폴더에 `db.properties`(필수), `map.properties`(선택)가 있어야 합니다.
   - 시간이 지난 대기 호출은 서버가 1분마다 "만료" 처리합니다.
2. **앱 설정**: `Texi` 폴더에 `client.properties` 를 만들고 켠 서버의 주소를 적습니다.
   ```
   server.url=http://localhost:8081      ← 서버 A (TaxiServer 면 8090)
   ```
3. **앱 켜기**: `taxi.gui.TaxiSharePrototype` 우클릭 → `Run As → Java Application`
   - 콘솔 첫 줄이 `[실행 모드] 서버 모드: http://localhost:8081` 이면 맞습니다.
   - 서버가 꺼져 있으면 켜자마자 "서버에 연결하지 못했습니다" 안내창이 뜹니다.

**다른 PC 에서 접속하기** (사용자 테스트를 여러 PC 로 할 때)

1. 서버 PC 에서 `cmd` → `ipconfig` → "IPv4 주소" 확인 (예: `192.168.0.15`)
2. 앱 PC 의 `client.properties` 에 `server.url=http://192.168.0.15:8081` (TaxiServer 면 8090)
3. 서버를 처음 켤 때 Windows 방화벽 창이 뜨면 **개인 네트워크 허용**을 누릅니다.
4. 두 PC 가 같은 와이파이(같은 네트워크)에 있어야 합니다. 앱 PC 에는 MySQL 이 없어도 됩니다.

### 직접 모드 (비상용)

`client.properties` 를 지우거나 `server.url=` 을 비워 두면, 앱이 예전처럼 MySQL 에 바로 접속합니다.
서버가 켜지지 않는 등 문제가 있을 때 시연을 이어 가는 용도입니다. (`db.properties` 필요)

- 창 아이콘은 `Texi/taxi_icon.png` 를 씁니다. (없으면 기본 아이콘)

### 시연 흐름 (선문대학교 → 천안터미널)

1. `user03@sunmoon.test` / `test1234` 로그인
2. 홈의 "자주 찾는 경로" 또는 "택시 호출하러 가기" → 출발지 `선문대학교`, 도착지 `천안터미널`, 인원 1인 → **택시 호출**
3. 매칭 제안 (여성 4명) → **수락하고 탑승하기** → 탑승중
4. **하차 완료 · 결제하기** → 결제 화면(내 몫 · 혼자 탔을 때보다 아낀 금액)
5. 동승자별 별점 → **평가 완료** (신고하기로 신고도 가능)

입력할 수 있는 장소 이름 (지도 API 없이): `선문대학교`(=선문대, 선문대 정문), `선문대 기숙사`, `천안터미널`, `천안역`, `천안역 서부광장`, `천안아산역`, `탕정역`.
지도 API 키가 있으면 다른 장소도 카카오 검색으로 찾습니다.

### 4주차 피드백 반영 기능

| 기능 | 화면에서 쓰는 법 |
|---|---|
| 동승인원 | 호출 화면의 "동승인원" 에서 `상관없음(최대 4인)` / `2인 매칭` / `3인 매칭`. 나와 일행을 포함해 택시에 탈 최대 인원이며, 매칭(알고리즘·DB 저장)이 이 인원을 넘지 않습니다 |
| 신분 | 회원가입 화면에서 `학생` / `일반` 중 하나를 고릅니다 (필수). 학생 확인 절차는 없습니다(자기 신고) |
| 동승자 유형 | 호출 화면의 "동승자 유형" 에서 `상관없음` / `학생` / `일반`. **매칭 조건**이라 서로의 조건을 모두 만족해야 매칭됩니다. 예) 내가 `학생` 을 고르면 학생과만, 상대가 `일반` 을 골랐다면 내가 일반이어야 함. 매칭 결과 화면에서 동승자 이름 옆에 **[학생]**(파랑) / **[일반]**(초록) 배지로 보입니다 |
| 탑승 선호 | 호출 화면의 "탑승 선호" 에서 `상관없어요` / `조용히 가고 싶어요` / `대화해도 좋아요`. 매칭 결과 화면의 동승자 이름 아래에 파란 글씨로 보입니다 ("상관없어요" 도 표시, **매칭 조건은 아님**) |
| 즐겨찾기 | 호출 화면 경로 입력칸 옆 **★** → 장소를 출발지·도착지로 넣기, 현재 출발지·도착지 추가, 삭제. **회원당 최대 5개**, 같은 별칭은 한 번만 |
| 비밀번호 | 회원가입·비밀번호 변경 모두 영문+숫자 **8~16자** |
| 회원 유형 | `USER`(일반) / `ADMIN`(관리자). 가입하면 항상 일반. 관리자는 `UPDATE member SET member_type = 'ADMIN' WHERE member_id = 번호;` 로만 지정 |

### 두 사람이 동시에 쓰는 테스트

서버를 켠 상태에서 `TaxiSharePrototype` 을 **두 번 실행**하면 창이 두 개 뜹니다. (각자 다른 로그인)
같은 성별의 새 계정 두 개로 같은 경로를 호출하면, 서로 매칭 → 한 명이 수락하면 "다른 동승자를 기다리고 있어요" → 둘 다 수락하면 자동으로 탑승중이 됩니다. (3초마다 상태 확인)

---

## 4. 테스트 회원 (시드 데이터)

비밀번호는 모두 **`test1234`** 입니다. 시드의 회원은 모두 가상 회원이라 매칭 제안을 자동으로 수락합니다.

신분: **학생** = 회원01·03·05·06·07·09, **일반** = 회원02·04·08·10. 대기 요청 중 회원06(20번)만 동승자 유형이 `학생` 이고 나머지는 `상관없음` 입니다.
탑승 선호: 회원06 `조용히 가고 싶어요`, 회원05 `대화해도 좋아요`, 회원09 `상관없어요` (회원03 시연에서 세 가지가 모두 보임).

| 이름 | 아이디 | 성별 | 확인할 수 있는 것 |
|---|---|---|---|
| 회원03 | user03@sunmoon.test | F | **시연 계정.** 호출 → 여성 4명 매칭 (회원06 > 회원09 > 회원05 순 점수) |
| 회원01 | user01@sunmoon.test | M | 남성끼리만 매칭, 2인 호출 |
| 회원06 | user06@sunmoon.test | F | 평점 높음 (4.8). 동승자 유형 `학생` → 일반 신분 여성이 호출하면 후보에서 빠짐 |
| 회원05 | user05@sunmoon.test | F | 평점 낮음 (1.6) |
| 회원09 | user09@sunmoon.test | F | 신규 회원 |
| 회원07 / 회원08 | user07 / user08@sunmoon.test | M | 평점 높음 / 낮음 |
| 회원04 | user04@sunmoon.test | F | 신고 2명 누적 → 로그인 시 경고, 1명 더 신고받으면 정지 |
| 회원02 | user02@sunmoon.test | M | 이용 정지 → 로그인 차단 |
| 회원10 | user10@sunmoon.test | M | 탈퇴 → 로그인 차단 |

자세한 시나리오는 `integration_seed.sql` 맨 위 주석에 있습니다.

---

## 5. 테스트 실행하기

모두 `Run As → Java Application` 으로 실행하고, 마지막 줄의 `결과: 통과 N개 / 실패 0개` 를 확인합니다.
**DB 를 쓰는 테스트는 실행 전에 `integration_seed.sql` 을 다시 넣으세요.** (테스트가 데이터를 바꾸기 때문)

| 테스트 | 위치 | 확인하는 것 | DB |
|---|---|---|---|
| `Week4FeatureTest` | taxi | 4주차 피드백: 회원 유형, 동승인원·동승자 유형·탑승 선호, 학생/일반 매칭 조건(후보 검색·매칭 저장·알고리즘), 반경 단계 확대, 즐겨찾기 5개 제한 (52개) | 필요 |
| `Week4RemoteTest` | taxi.server | 4주차 피드백을 **서버 모드(HTTP)** 로: 비밀번호 길이, 회원 유형·신분, 즐겨찾기, 동승인원, "학생만" 조건, 신분·탑승 선호 표출 (19개) | 필요 |
| `PasswordBoundaryTest` | Login_API | 비밀번호 7·8·16·17자 경계값 + 문자 규칙 (14개) | 불필요 |
| `AppServiceTest` | taxi.app | 호출→매칭→탑승→결제→평점·신고, 회원가입, 프로필, 만료·재호출·거절, 일행 인원 (63개) | 필요 |
| `RemoteFlowTest` | taxi.server | **서버 모드** 전체 흐름(두 명) + 보안(토큰 없음·가짜 토큰·로그아웃한 토큰·남의 번호·큰 요청 거절·로그인 5회 실패 잠금) (54개). 인자 없이 실행하면 서버를 스스로 켜고, 인자로 `http://localhost:8081` 을 주면 켜 둔 서버 A 로 시험 | 필요 |
| `SameGenderTest` | taxi | 동성끼리만 후보·매칭 (7개) | 필요 |
| `ReportPenaltyTest` | taxi | 서로 다른 3명 신고 → 정지 (25개) | 필요 |
| `ReviewSmokeTest` | taxi | 평점·신고 저장 규칙 (12개) | 필요 |
| `RatingScoreTest` | taxi | 베이지안 평점 점수 | 필요 |
| `ConsentTest` | Texi_signup | 개인정보·위치정보 동의 (10개) | 필요 |
| `AuthSmokeTest` | Login_API | 회원가입·로그인 저장 | 필요 |
| `SimulatorSanityTest` | taxi.algorithm.sim | 시뮬레이터가 매칭 규칙을 지키는지 (10개) | 불필요 |
| `MapSmokeTest` | taxi.map | 카카오 키 동작 + 경로 선 보정 이미지 | 불필요 (키 필요) |

통합 테스트 체크리스트(35개 항목)와 발견한 버그는 팀 공유 시트 "택시 합승앱 통합 테스트 체크리스트"에 정리되어 있습니다.

---

## 6. 성능 비교 (규칙 기반 vs 점수 기반)

**`taxi.algorithm.sim.PerformanceComparison`** 실행 (DB 필요 없음, 1초 안에 끝남)
→ Console 에 결과표, `Texi/performance_result.csv` 저장 (엑셀로 열림)

- 수요 3단계(시간당 20·40·80건) x 씨앗 값 20개, 같은 가상 사용자로 세 방식 비교
  - 규칙 기반 (반경 1.5km + 시간창 **5분**), 규칙 기반 (시간창 **10분**), 점수 기반
- 지표: 매칭 성공률, 평균 대기시간, 평균 우회 거리·우회율, 요금 절감률(매칭/전체), 평균 합승 인원
- 가상 사용자 가정(출발지·목적지 비율 등)은 `VirtualUserGenerator.java` 맨 위 주석에 있습니다.

요약: 같은 대기 조건(시간창 10분)에서 **매칭 성공률은 거의 같고, 점수 기반이 우회를 약 1/3 로 줄입니다** (우회율 30% 초과 0%).
규칙 기반의 성공률은 시간창 값에 크게 좌우됩니다 (혼잡 기준 3분 47.7% / 5분 61.3% / 10분 77.9%).

---

## 7. 카카오 지도 API 설정 (선택)

### 7-1. 키 받기
1. [카카오 디벨로퍼스](https://developers.kakao.com) 로그인 → `앱` → `앱 생성`
2. 앱 관리 → `카카오맵` → `사용 설정` 의 상태를 **ON**
3. `앱 → 플랫폼 키` 에서 **REST API 키** 복사 (JavaScript 키 아님)
   - 개발자 계정의 첫 번째 카카오맵 앱은 무료 쿼터 안에서 비즈월렛 연결이 필요 없습니다.

### 7-2. 넣기
`map.properties.example` → `map.properties` 로 복사 → `kakao.rest.key=` 에 키 붙여 넣기

### 7-3. 확인
`taxi.map.MapSmokeTest` 실행 → `3개 모두 성공` 이면 정상
- `map_test.png` : 지도 이미지
- `map_route_test.png` : **경로 선 보정 이미지.** 카카오 핀의 뾰족한 끝이 빨간 동그라미 가운데에 오면 정상
  - 동그라미가 핀보다 지도 가운데 쪽 → `kakao.map.scale.adjust` 값을 줄임 (예: 0.4)
  - 동그라미가 핀보다 바깥쪽 → 값을 키움 (예: 2.5)

### 7-4. 동작 방식
- 장소: 등록된 시연 장소 7곳을 먼저 찾고, 없으면 카카오 장소 검색
- 거리: 예상 요금과 **최종 매칭된 경로 한 번만** 실제 도로 거리 사용 (후보 점수 계산은 직선거리 x 1.25 → 사용량 절약)
- 키가 없거나 인터넷이 끊기거나 3초 안에 답이 없으면 **예전 방식으로 자동 전환** (앱은 멈추지 않음)
- 같은 질문은 프로그램이 켜져 있는 동안 메모리에 캐시 (파일·DB 에 저장하지 않음)

> 약관 참고: 카카오 로컬 API 결과는 실시간 호출로만 쓰도록 되어 있습니다. 앱은 사용자가 고른 장소의 이름·좌표를 합승 요청 기록에 저장하므로, 보고서에 이 점을 적어 두었습니다.

---

## 8. 사용자 테스트 데이터 비식별 처리

소규모 사용자 테스트 뒤, 결과 분석·보고서에 쓸 데이터는 **`anonymize.sql`** 로 만듭니다.

```
source C:/경로/Java_Project_Texi/Texi/anonymize.sql
```
- 원본 `taxi_share` 는 **건드리지 않고**, 비식별 사본 DB `taxi_share_anon` 을 새로 만듭니다. (다시 실행하면 새로 덮어씀)
- 이메일·닉네임·비밀번호·동승 스타일·신고 내용(자유 입력) 제거, 좌표는 약 100m 단위로 뭉갬, 시각은 테스트 시작 기준 경과 시간으로 바꿈
- 회원 유형·신분·동승인원·동승자 유형은 그대로 남기고, 즐겨찾기는 장소가 드러나므로 **회원별 개수만** 남깁니다.
- 실행 후 맨 아래 확인 쿼리 결과가 모두 0 이어야 합니다.
- 분석이 끝나면 원본 DB 의 실제 사용자 데이터는 지우거나 `integration_seed.sql` 로 초기화하세요.

---

## 9. 코드 구조

```
Texi/
├─ integration_seed.sql      ★ DB 초기화 + 시연 데이터 (이것만 실행)
├─ anonymize.sql             사용자 테스트 데이터 비식별 사본 만들기
├─ schema.sql, *_migration.sql   빈 DB 용 테이블 구조
├─ db.properties.example, map.properties.example, client.properties.example, server.properties.example
├─ taxi_icon.png
├─ lib/mysql-connector-j-26.10.0.jar
└─ src/
   ├─ taxi/gui/        화면 (Swing). TaxiSharePrototype 이 시작점
   ├─ taxi/server/     ApiDispatcher (요청 처리: 토큰·기능 분기·오류 변환·푸시 대상 고르기, 서버 A 와 TaxiServer 가 같이 씀),
   │                   LoginGuard (로그인 실패 잠금),
   │                   TaxiServer (JDK 내장 HTTP 서버, 비상용), RemoteFlowTest
   ├─ taxi/db/         DBConnection, ConfigFiles (설정 폴더 지정: taxi.config.dir)
   ├─ taxi/app/        AppService (화면이 부르는 유일한 창구, 서버 안에서는 사람마다 하나),
   │                   RemoteAppService (서버 모드에서 HTTP 로 서버에 부탁), PushClient (STOMP 푸시 받기),
   │                   ApiJson (JSON 변환), Session, MatchView ...
   ├─ taxi/algorithm/  ScoreBasedMatcher (점수 기반), RuleBasedMatcher (규칙 기반)
   │   └─ sim/         가상 사용자 생성기, 시뮬레이터, 성능 비교
   ├─ taxi/map/        카카오 지도 API (MapService, KakaoMapClient, 경로 선 MapProjection·RouteOverlay)
   ├─ taxi/dao/        SQL 실행 (MemberDAO, RideRequestDAO, RideMatchDAO, RatingDAO, ReportDAO ...)
   ├─ taxi/service/    평점·신고·신고 누적 규칙 (RatingService, ReportService, ReportPenaltyService)
   ├─ taxi/model/      테이블 한 행을 담는 클래스
   ├─ Login_API/auth/  회원가입·로그인·프로필 (AuthService, PasswordHasher)
   └─ Texi_signup/     개인정보·위치정보 동의
```

흐름 (서버 모드):
`화면(gui) → RemoteAppService ──HTTP──▶ 서버 A ApiController (또는 TaxiServer) → ApiDispatcher → AppService → 알고리즘 / 지도 / DAO·Service → MySQL`

화면은 DB 나 알고리즘을 직접 부르지 않고 `AppService` 만 부릅니다. 서버 모드에서는 `AppService.getInstance()` 가 `RemoteAppService`(AppService 를 상속)를 돌려주므로 화면 코드는 두 모드에서 같습니다. 예상 요금·지도 그리기는 DB 를 쓰지 않아서 앱 PC 에서 바로 계산합니다. DB·지도 작업은 `BackgroundTask`(SwingWorker)로 뒤에서 실행해서 화면이 멈추지 않게 했습니다.

### 입력 규칙 (AuthService)

| 항목 | 규칙 |
|---|---|
| 아이디 | 이메일 형식, 100자 이하, 중복 불가 (소문자로 저장) |
| 비밀번호 | 영문과 숫자를 모두 포함한 **8~16자** (`PASSWORD_MIN`·`PASSWORD_MAX`). `pbkdf2$반복횟수$솔트$해시` 로 저장 |
| 닉네임 | 한글·영문·숫자 2~10자, 중복 불가 |
| 성별 | `M` / `F`. 가입 후 변경 불가 (동성 합승 규칙) |
| 동승 스타일 | 100자 이하, 선택 |
| 합승 요청 | 일행 1~3명, 같은 시간대에 진행 중인 요청 1개만 |
| 동승인원 | 2~4인, 일행 수보다 커야 함 (일행 2명 + 2인 매칭은 거부) |
| 즐겨찾기 | 회원당 최대 5개, 별칭 20자 이하·중복 불가, 내 것만 삭제 |

### 보안 구조 (서버 모드)

| 위협 | 막는 방법 |
|---|---|
| 앱 파일에서 DB 비밀번호를 꺼내 DB 에 직접 접속 | 앱에는 DB 계정이 없음 (`db.properties` 는 서버 PC 에만). 앱은 서버가 열어 둔 기능만 쓸 수 있음 |
| 남인 척 요청 (회원 번호를 바꿔 보내기) | 로그인하면 256비트 무작위 토큰 발급. 서버는 요청 본문의 회원 번호를 쓰지 않고 토큰으로 사람을 찾음 |
| 로그인 없이 기능 호출, 가짜·만료된 토큰 | 401 거절. 로그아웃하거나 2시간 동안 요청이 없으면 토큰 폐기 |
| 비밀번호 무차별 대입 | 같은 아이디로 10분 안에 5번 틀리면 5분 동안 로그인 잠금 (HTTP 429). 없는 아이디도 똑같이 세서 가입 여부를 알 수 없음 (`LoginGuard`) |
| 푸시 엿듣기 | 푸시 구독 주소는 로그인마다 무작위(256비트)로 만들고, 신호에는 "바뀌었다" 는 사실만 담음. 실제 내용은 토큰이 있어야 조회 |
| SQL 인젝션 | 모든 SQL 이 `PreparedStatement` 의 `?` 로 값을 넘김 + 입력 형식 검사 |
| 아주 큰 요청으로 서버 메모리 채우기 | 요청 본문 64KB 제한 (413) |
| 비밀번호 유출 | PBKDF2-SHA256(65,536회, 솔트 16바이트) 해시로만 저장, 서버 응답에 해시를 넣지 않음 |

남은 한계: 통신이 암호화되지 않은 HTTP 입니다(같은 와이파이 안에서 엿볼 수 있음, 실서비스라면 HTTPS). 로그인 잠금은 아이디 기준이라, 아이디를 바꿔 가며 시도하는 공격은 IP 기준 제한이 더 필요합니다. 잠금·로그인 정보는 서버 메모리에 있어서 서버를 다시 켜면 초기화됩니다.
서버 PC 의 `db.properties` 에는 root 대신 권한을 줄인 계정을 쓰는 것을 권장합니다:
```sql
CREATE USER 'taxi_app'@'localhost' IDENTIFIED BY '강한비밀번호로바꾸기';
GRANT SELECT, INSERT, UPDATE ON taxi_share.* TO 'taxi_app'@'localhost';
```

### 계획서와 다르게 구현한 점

- **서버 A (Spring Boot)** → 통합 서버로 연결했습니다 (`server-a/` 의 `ApiController` → `ApiDispatcher`). 매칭 결과는 **STOMP 푸시**로 바로 알립니다: 누가 매칭을 만들거나 수락·거절하면 같은 매칭의 다른 사람 앱에 신호가 가고(약 0.1~0.25초), 앱이 바로 새로 읽습니다. 폴링(찾는 중 5초, 수락 대기 3초)은 푸시가 끊겼을 때를 위한 안전망으로 남겨 두었습니다. 비상용 `TaxiServer` 에는 푸시가 없어서 폴링만으로 동작합니다.
  - 서버 A 의 STOMP 매칭(메모리 대기열, 규칙 기반)은 별도 기능으로 그대로 두었고, 통합 앱의 매칭은 DB 와 점수 기반 매칭을 씁니다.
  - 같은 요청 처리부(`ApiDispatcher`)를 JDK 내장 서버(`TaxiServer`)로도 띄울 수 있어서, Spring 서버에 문제가 있을 때 비상용으로 씁니다.
  - 서버 A 담당이 만든 Spring Boot STOMP 서버는 저장소의 `server-a/` 폴더에 있습니다 (실행 방법은 저장소 루트 README).
  - Swing 앱에 연결하지 않은 이유
    1. 서버 A는 메모리에만 저장하고, Swing 앱은 MySQL(회원·요청·매칭·평점·신고)을 기준으로 동작합니다. 연결하려면 두 쪽의 데이터를 맞추는 작업이 필요합니다.
    2. 서버 A에는 자체 규칙 기반 매칭(±15분, 출발지 500m, 도착지 1km)이 들어 있어서, 3주차 점수 기반 매칭(`ScoreBasedMatcher`)과 동성 합승 규칙을 쓰지 않습니다.
    3. Swing 앱에 STOMP 클라이언트 라이브러리를 새로 넣어야 합니다.
  - 일정상 4주차에 이를 바꾸는 것은 위험해서, 시연은 `AppService` 방식으로 하고 서버 A는 별도 결과물로 보여 줍니다.
- **이메일 인증** → 제외 (팀 결정)

---

## 10. 자주 나는 오류

| 증상 | 원인 / 해결 |
|---|---|
| `Selection does not contain a main type` / `Editor does not contain a main type` | `Texi/src` 가 소스 폴더로 인식되지 않음 → [2-2](#2-2-texi-폴더를-자바-프로젝트로-열기) 대로 `Texi` 폴더를 자바 프로젝트로 다시 열기 |
| `BufferedImage cannot be resolved`, 여러 패키지에 빨간 X | `module-info.java` 가 있음 → 지우고 `Project → Clean` |
| `Failed to open file ... error: 2` (source 명령) | 경로가 틀림. Properties → Location 으로 경로 확인, `\` → `/` |
| `Failed to open file ... error: 22` | 경로가 틀림(`사용자이름` 을 그대로 썼거나 `\` 를 안 바꿈), 또는 따옴표를 붙임 → `Properties → Resource → Location` 의 실제 경로를 `/` 로 바꿔서 다시 |
| `AppServiceTest` 에서 `IndexOutOfBoundsException: Index 0 out of bounds` | 시드가 오래됐거나(6시간 경과) 이미 매칭에 써 버림 → `integration_seed.sql` 다시 실행 |
| 매칭 후보가 하나도 안 나옴 | ① 시드 재실행 ② MySQL 서버 시간대가 KST 가 아님 → `SELECT NOW();` 가 한국 시간인지 확인, 아니면 `SET GLOBAL time_zone = '+09:00';` |
| 시작하자마자 "MySQL 에 연결하지 못했습니다" | MySQL 서비스가 꺼짐, 또는 `db.properties` 의 비밀번호·주소 오류 |
| "DB 설정 파일(db.properties)을 읽지 못했습니다" | `Texi` 폴더에 `db.properties` 가 없음 |
| `No suitable driver found` | MySQL jar 가 Build Path 에 없음 → `lib/` 의 jar 우클릭 → Build Path → Add to Build Path |
| 지도가 "예시 지도"로만 나옴 | `map.properties` 없음/키 오류. Console 의 `[지도]` 줄 확인. 401 = 키 오류, 403 = 카카오맵 사용 설정 OFF |
| 받은 뒤 빨간 X 가 남아 있음 | 프로젝트 클릭 → **F5** (새로고침) |
| "서버에 연결하지 못했습니다" | `TaxiServer` 가 꺼져 있음, 또는 `client.properties` 의 주소·포트가 틀림. 다른 PC 면 같은 와이파이인지, 서버 PC 방화벽에서 허용했는지 확인 |
| 서버 콘솔에 `Port 8081 was already in use` / `Address already in use` | 포트를 다른 프로그램이 씀 → 서버 A 는 `server-a/src/main/resources/application.properties` 의 `server.port`, TaxiServer 는 `server.properties` 의 `server.port` 를 바꾸고, 앱의 `client.properties` 포트도 똑같이 |
| 서버 A 콘솔에 `db.properties 를 찾지 못했습니다` | `Texi` 폴더에 `db.properties` 가 없음 → 만들기 |
| 쓰던 중 "로그인이 필요합니다. 다시 로그인해 주세요." | 서버를 다시 켰거나 2시간 동안 요청이 없어서 로그인이 끊김 → 프로필에서 로그아웃 후 다시 로그인 |
| 콘솔에 `[실행 모드] 직접 모드` 가 나옴 | `Texi` 폴더에 `client.properties` 가 없음 (의도한 게 아니면 만들기) |
