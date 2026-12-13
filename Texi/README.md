# Texi - 택시 합승 앱 DB / 로그인·회원가입 / 평점·신고 API (서버 B)

Java Swing 화면에서 사용하는 **MySQL DB 계층(DAO)**, **로그인·회원가입 API**, **동의 처리**, **평점·신고 API** 입니다.
저장소 루트의 Spring Boot 프로젝트(`src/main/java`)와는 별개의 이클립스 Java 프로젝트입니다.

> **처음이면 "1. 처음 설정하기"만 순서대로 따라 하면 됩니다.** (약 10분)
> 필요한 것: JDK 11 이상, MySQL 8.0.16 이상, MySQL Workbench(또는 mysql 콘솔), Eclipse

## 폴더 구성

```
Texi/
├─ integration_seed.sql       ★ DB 를 한 번에 새로 만드는 파일 (테이블 + 시연용 데이터). 처음 설정은 이것만 실행
├─ deidentify_export.sql      사용자 테스트 데이터를 비식별 처리해서 taxi_share_export DB 로 복사 (7장)
├─ schema.sql                 테이블 정의 원본 (참고용. 단독 실행하면 최신 컬럼이 빠져 있어 프로그램이 동작하지 않음)
├─ consent_migration.sql      ┐
├─ ride_migration.sql         │ 예전에 만든 DB 를 지우지 않고 최신 구조로 올릴 때만 사용 (1-6 참고)
├─ gender_migration.sql       │
├─ week4_migration.sql        ┘
├─ db.properties.example      DB 접속 설정 예시 (복사해서 db.properties 로 사용)
├─ lib/mysql-connector-j-26.10.0.jar   MySQL JDBC 드라이버
└─ src/
    ├─ Login_API/
    │   ├─ auth/AuthService.java       ★ 회원가입 / 로그인 / 이메일·닉네임 중복검사
    │   ├─ auth/PasswordHasher.java      비밀번호 해시 (PBKDF2, 솔트 포함)
    │   ├─ auth/AuthException.java       화면에 보여줄 오류 메시지용 예외
    │   ├─ AuthSmokeTest.java            회원가입·로그인 확인 (DB 필요)
    │   └─ PasswordBoundaryTest.java     비밀번호 8~16자 경계값 테스트 (DB 불필요)
    ├─ Texi_signup/                    ★ 개인정보·위치정보 동의 처리 (자세한 내용은 그 폴더의 README.md)
    └─ taxi/
        ├─ service/                    ★ 평점·신고 API
        │   ├─ RatingService.java          평점 제출 / 평균 평점 조회 / 매칭 점수용 평점 요약
        │   ├─ ReportService.java          신고 제출
        │   └─ ReportPenaltyService.java   신고 누적 처리 (서로 다른 3명 → 이용정지)
        ├─ dao/                        SQL 실행 클래스
        │   ├─ MemberDAO            회원 (회원 유형 USER/ADMIN 포함)
        │   ├─ RideRequestDAO       합승 요청 (동승인원·탑승선호, 후보 검색, 동승자 선호 표출)
        │   ├─ RideMatchDAO         매칭 저장·수락·완료
        │   ├─ RatingDAO / ReportDAO / ReportPenaltyDAO
        │   └─ FavoritePlaceDAO     즐겨찾기 장소 (회원당 최대 5개)
        ├─ db/DBConnection.java        db.properties 를 읽어 MySQL 연결 생성
        ├─ model/                      테이블 한 행을 담는 클래스 (Member, RideRequest, FavoritePlace ...)
        └─ *Test.java                  동작 확인용 main (6장 표 참고)
```

구조:
- `Swing 화면 → AuthService / RatingService / ReportService (입력 규칙 검사) → DAO (SQL) → MySQL`
- 화면은 SQL 을 몰라도 되고, 서비스·DAO 의 메서드만 부르면 됩니다.

---

## 1. 처음 설정하기 (팀원 각자 1번)

### 1-1. 저장소 받기
```
git clone https://github.com/nohkeonho/Java_Project_Texi.git
```
이미 받아 두었다면 `git pull` 로 최신 코드를 받습니다.

### 1-2. DB 만들기 (`integration_seed.sql` 하나만 실행)

**방법 A. MySQL Workbench (추천)**
1. `File → Open SQL Script...` → `Texi/integration_seed.sql` 선택
2. 번개 아이콘 ⚡ (Execute all) 클릭

**방법 B. mysql 콘솔**
```
mysql -u root -p
mysql> source C:/Users/내이름/eclipse-workspace/Java_Project_Texi/Texi/integration_seed.sql
```
- 파일 이름만 쓰면 안 되고 반드시 앞에 `source` 를 붙인다.
- 경로의 `\` 는 `/` 로 바꿔 쓴다. (mysql 콘솔에서 `\` 는 특수문자)
- `error: 2` 가 나오면 경로가 틀린 것 → 이클립스에서 파일 우클릭 → `Properties → Location` 의 경로를 복사해서 사용

> ⚠ 이 파일은 `taxi_share` DB 를 **통째로 지우고 다시 만듭니다.** 테스트 데이터가 꼬였을 때도 다시 실행하면 처음 상태로 돌아갑니다.
> ⚠ 이 파일을 실행했다면 `*_migration.sql` 은 실행하지 않습니다. (이미 다 들어 있어서 `Duplicate column` 오류가 남)

확인:
```sql
USE taxi_share;
SELECT member_id, nickname, gender, member_type, status FROM member;   -- 테스트 회원 10명이 보이면 성공
```

### 1-3. 이클립스 프로젝트로 가져오기
1. `File → New → Java Project`
2. 프로젝트 이름 `Texi`, **Use default location 체크 해제** → Location 에 저장소의 `Texi` 폴더 선택 → Finish
3. `lib/mysql-connector-j-26.10.0.jar` 우클릭 → `Build Path → Add to Build Path`
   (Referenced Libraries 에 jar 가 보이면 성공)
4. 콘솔 한글이 깨지면: `Run → Run Configurations → Common → Encoding` 을 **UTF-8** 로

### 1-4. DB 접속 설정 파일 만들기
1. `db.properties.example` 을 복사해서 같은 위치(`Texi` 폴더)에 `db.properties` 로 저장
2. `db.password=` 뒤에 **본인 MySQL 비밀번호** 입력

> ⚠ `db.properties` 는 비밀번호가 들어 있어서 `.gitignore` 로 제외되어 있습니다. **절대 커밋하지 마세요.**
> 프로그램은 실행 폴더에서 `db.properties` 를 찾으므로, 이클립스 실행 시 작업 폴더가 `Texi` 여야 합니다(기본값).

### 1-5. 동작 확인
1. `taxi/DbSmokeTest.java` 실행 → `연결 성공! DB: taxi_share`
2. `taxi/Week4FeatureTest.java` 실행 → 마지막 줄 `결과: 통과 28개 / 실패 0개`

두 개가 통과하면 설정 끝입니다. 나머지 테스트는 6장 표를 참고하세요.

### 1-6. (선택) 예전에 만든 DB 를 지우지 않고 최신 구조로 올리기
지금 DB 에 지우면 안 되는 데이터가 있을 때만 사용합니다. 아래 표에서 **아직 실행하지 않은 파일만** 위에서부터 차례로 한 번씩 실행합니다.
어떤 것을 실행했는지 모르겠으면 데이터를 포기하고 1-2 의 `integration_seed.sql` 을 쓰는 것이 가장 안전합니다.

| 순서 | 파일 | 추가되는 것 | 이미 실행했는지 확인하는 쿼리 (결과가 나오면 실행한 것) |
|---|---|---|---|
| 1 | `consent_migration.sql` | 개인정보 동의 시각 | `SHOW COLUMNS FROM member LIKE 'privacy_agreed_at';` |
| 2 | `ride_migration.sql` | 요청 인원, 매칭 전체 점수 | `SHOW COLUMNS FROM ride_request LIKE 'passenger_count';` |
| 3 | `gender_migration.sql` | 동성 합승 전용 (`same_gender_only` 삭제) | `SHOW COLUMNS FROM ride_request LIKE 'same_gender_only';` → **결과가 없으면** 실행할 필요 없음 |
| 4 | `week4_migration.sql` | 회원 유형, 동승인원·탑승선호, 즐겨찾기 | `SHOW COLUMNS FROM member LIKE 'member_type';` |

> `gender_migration.sql` 은 11/23 이전에 만든 DB 에서만 필요합니다. 최신 `schema.sql` 로 만든 DB 에서 실행하면
> `Can't DROP 'same_gender_only'` 오류가 나는데, 이미 반영된 상태라는 뜻이므로 무시해도 됩니다.

---

## 2. Swing 화면에 연결하기

화면 클래스에서 `AuthService` 하나만 사용하면 됩니다. SQL 은 몰라도 됩니다.

| 화면 동작 | 호출할 메서드 | 반환값 |
|---|---|---|
| 아이디(이메일) 중복확인 버튼 | `isEmailAvailable(email)` | 사용 가능하면 `true` |
| 닉네임 중복확인 버튼 | `isNicknameAvailable(nickname)` | 사용 가능하면 `true` |
| 회원가입 버튼 | `signUp(email, pw, pwConfirm, nickname, gender)` | 새 `member_id` |
| 로그인 버튼 | `login(email, pw)` | 로그인한 `Member` |

모든 메서드는 실패하면 `AuthException` 을 던지고, `getMessage()` 에 화면에 그대로 보여줄 문구가 들어 있습니다.

```java
import Login_API.auth.AuthException;
import Login_API.auth.AuthService;
import taxi.model.Member;

AuthService auth = new AuthService();

// 회원가입 버튼
try {
    auth.signUp(emailField.getText(),
                new String(pwField.getPassword()),
                new String(pwConfirmField.getPassword()),
                nicknameField.getText(),
                maleRadio.isSelected() ? "M" : "F");
    JOptionPane.showMessageDialog(this, "회원가입 완료!");
} catch (AuthException ex) {
    JOptionPane.showMessageDialog(this, ex.getMessage());
}

// 로그인 버튼
try {
    Member me = auth.login(emailField.getText(), new String(pwField.getPassword()));
    // me.getMemberId() 를 합승 요청(RideRequestDAO) 등 다른 화면에 넘겨서 사용
} catch (AuthException ex) {
    JOptionPane.showMessageDialog(this, ex.getMessage());
}
```

---

## 3. 입력 규칙

| 항목 | 규칙 | 바꾸려면 (`AuthService.java`) |
|---|---|---|
| 아이디 | 이메일 형식, 100자 이하, 대소문자 구분 없이 중복 불가(소문자로 저장) | `EMAIL_PATTERN` |
| 비밀번호 | **영문과 숫자를 모두 포함한 8~16자**, 특수문자·공백 불가 (경계값 테스트: `Login_API/PasswordBoundaryTest`) | 길이는 `PASSWORD_MIN`·`PASSWORD_MAX`, 문자 규칙은 `PASSWORD_PATTERN` |
| 닉네임 | 한글·영문·숫자 2~10자, 중복 불가 | `NICKNAME_PATTERN` |
| 성별 | `"M"` 또는 `"F"` | — |

그 외 동작:
- 비밀번호는 원문 대신 `pbkdf2$반복횟수$솔트$해시` 형식으로 `password_hash` 컬럼에 저장합니다.
- 로그인 실패 시 "아이디 없음"과 "비밀번호 틀림"을 같은 메시지로 보여줍니다. (가입된 이메일 노출 방지)
- `status` 가 `SUSPENDED`(이용정지), `WITHDRAWN`(탈퇴)인 회원은 로그인할 수 없습니다.
- 중복확인 직후 다른 사람이 같은 값으로 먼저 가입해도, DB 의 UNIQUE 제약이 막고 "이미 사용 중" 메시지를 보여줍니다.

---

## 4. 평점·신고 API

### 4-1. 동작 확인
`taxi/ReviewSmokeTest.java` 실행 → 마지막 줄이 `결과: 통과 12개 / 실패 0개` 이면 정상입니다.
(테스트용 가상 회원 2명과 완료된 매칭 1건을 만든 뒤 평점·신고 규칙을 차례로 확인합니다.)

```sql
USE taxi_share;
SELECT * FROM rating ORDER BY rating_id DESC LIMIT 5;
SELECT * FROM report ORDER BY report_id DESC LIMIT 5;
```

> 실행할 때마다 가상 회원(`is_virtual = 1`) 2명과 매칭 1건이 쌓입니다. 실제 회원과는 `is_virtual` 로 구분됩니다.

### 4-2. Swing 화면에 연결하기

| 화면 동작 | 호출할 메서드 | 반환값 |
|---|---|---|
| 평점 제출 버튼 | `ratingService.submit(matchId, raterId, rateeId, score)` | 저장하면 `true`, `score` 가 `null` 이면 건너뛰고 `false` |
| 신고 제출 버튼 | `reportService.submit(matchId, reporterId, reportedId, detail)` | 저장하면 `true`, 내용이 비었으면 건너뛰고 `false` |
| 평균 평점 표시 | `ratingService.getAverageRating(memberId)` / `getRatingCount(memberId)` | 평균(0.0~5.0) / 받은 개수 |

```java
import java.sql.SQLException;
import taxi.service.RatingService;
import taxi.service.ReportService;

RatingService ratingService = new RatingService();
ReportService reportService = new ReportService();

try {
    // selectedScore: 선택 안 했으면 null (Integer 타입)
    ratingService.submit(matchId, myId, partnerId, selectedScore);
    // 빈칸이면 알아서 건너뜀
    reportService.submit(matchId, myId, partnerId, reportArea.getText());
} catch (IllegalArgumentException | IllegalStateException e) {
    JOptionPane.showMessageDialog(this, e.getMessage());   // 사용자에게 보여줄 안내
} catch (SQLException e) {
    JOptionPane.showMessageDialog(this, "서버(DB) 연결에 문제가 생겼습니다.");
}
```

### 4-3. 규칙

| 항목 | 규칙 |
|---|---|
| 평점 | 1~5점 정수 (0.5점 없음). 미입력(`null`)이면 저장하지 않고 넘어감. 저장 시 받은 사람의 평균 평점·개수 자동 갱신 |
| 신고 | 내용이 비었거나 공백뿐이면 저장하지 않고 넘어감. 1000자 이하. 사유는 `OTHER`(기타)로 저장 (사유를 받는 `submit(..., Report.Reason, detail)` 도 있음) |
| 공통 | **완료(`COMPLETED`)된 매칭**에 함께 탄 사람끼리만 가능. 자기 자신 불가. 같은 매칭에서 같은 사람에게 중복 불가 |

오류 종류: 잘못된 값 → `IllegalArgumentException`, 중복·완료 전 매칭 → `IllegalStateException`, DB 문제 → `SQLException`

---

## 5. 4주차 추가 기능

### 5-1. 회원 유형 (`member.member_type`)
| 값 | 의미 |
|---|---|
| `USER` | 일반 회원. 회원가입하면 항상 이 값 |
| `ADMIN` | 관리자. 가입 화면에서는 고를 수 없고 SQL 로만 지정 |

```java
if (me.isAdmin()) { /* 관리자 메뉴 보이기 */ }
memberDAO.isAdmin(memberId);                              // 관리자 전용 기능 앞에서 권한 확인
memberDAO.updateMemberType(memberId, Member.Type.ADMIN);  // 관리자 지정 (테스트·초기 설정용)
```
SQL 로 지정: `UPDATE member SET member_type = 'ADMIN' WHERE member_id = 1;`

### 5-2. 동승인원·탑승 선호 유형 (`ride_request`)
| 필드 | 의미 | 값 |
|---|---|---|
| `passengerCount` | 내 일행 수 (본인 포함) | 1~3 |
| `desiredRiders` | 동승인원 = 나 포함 택시 전체 희망 인원 (호출 화면의 "N인 매칭") | 2~4, 일행 수보다 커야 함 |
| `ridePref` | 탑승 선호 유형 | `ANY` 상관없어요 / `QUIET` 조용히 가고 싶어요 / `TALK` 대화해도 좋아요 |

- 매칭 후보 검색과 매칭 저장에서 "두 사람이 원하는 동승인원 중 작은 쪽"을 넘는 조합은 제외합니다.
- 탑승 선호 유형은 매칭 조건이 아니고, 매칭 결과 화면에 **보여 주기만** 합니다.

```java
r.setDesiredRiders(2);                          // 2인 매칭
r.setRidePref(RideRequest.RidePref.QUIET);
requestDAO.insert(r);

// 매칭 결과 화면: 같이 타는 사람의 선호 유형 표출
for (RidePartner p : requestDAO.findPartners(matchId, me.getMemberId())) {
    partnerLabel.setText(p.toDisplayText());    // "최민준 (1명) · 조용히 가고 싶어요"
}
```
> ⚠ 호출 화면의 "1인" 버튼은 DB 규칙(2인부터)과 맞지 않으므로 2~4인으로 바꿔서 연결할 것

### 5-3. 즐겨찾기 장소 (`favorite_place`)
- 별칭(예: "집") + 구역 이름(예: "선문대 기숙사 앞") + 좌표. **회원당 최대 5개**, 같은 별칭 중복 불가.

```java
FavoritePlaceDAO favDAO = new FavoritePlaceDAO();
try {
    favDAO.insert(new FavoritePlace(myId, "집", "선문대 기숙사 앞", 36.8005, 127.0770));
} catch (IllegalArgumentException | IllegalStateException e) {
    JOptionPane.showMessageDialog(this, e.getMessage());   // "즐겨찾기는 최대 5개까지 ..." 등
}
List<FavoritePlace> list = favDAO.findByMemberId(myId);   // JComboBox 에 그대로 넣으면 "집 - 선문대 기숙사 앞"
favDAO.countByMemberId(myId);                              // 5 이면 추가 버튼 비활성화
favDAO.delete(favoriteId, myId);                           // 내 것만 삭제됨
```

---

## 6. 테스트 목록

이클립스에서 파일 우클릭 → `Run As → Java Application`. **DB 가 필요한 테스트는 1-2 를 먼저** 해야 합니다.

| 파일 | 확인하는 것 | DB | 정상 결과 |
|---|---|---|---|
| `taxi/DbSmokeTest` | DB 연결 | 필요 | `연결 성공! DB: taxi_share` |
| `Login_API/PasswordBoundaryTest` | 비밀번호 7·8·16·17자 경계값 | 불필요 | `통과 14개 / 실패 0개` |
| `Login_API/AuthSmokeTest` | 회원가입·로그인 | 필요 | 1)~5) 모두 출력, `type=USER` |
| `Texi_signup/ConsentTest` | 동의 체크박스 검사 | 불필요 | 실패 0개 |
| `taxi/RideSaveTest` | 요청·매칭 저장, 잘못된 입력 차단 | 필요 | `[정상 차단]` 4줄 |
| `taxi/SameGenderTest` | 동성끼리만 매칭 | 필요 | `통과 7개 / 실패 0개` |
| `taxi/ReviewSmokeTest` | 평점·신고 | 필요 | `통과 12개 / 실패 0개` |
| `taxi/RatingScoreTest` | 평점이 매칭 점수에 반영 | 필요 | 후보 점수 출력 |
| `taxi/ReportPenaltyTest` | 신고 누적 → 이용정지 | 필요 | `통과 25개 / 실패 0개` |
| `taxi/Week4FeatureTest` | 회원 유형, 동승인원·선호, 즐겨찾기 5개 제한 | 필요 | `통과 28개 / 실패 0개` |

> 테스트를 돌릴 때마다 가상 회원(`is_virtual = 1`)이 쌓입니다. 시연 전에는 `integration_seed.sql` 을 다시 실행해서 깨끗한 상태로 만드세요.

---

## 7. 수집 데이터 비식별 처리 (사용자 테스트 후)

같은 학과·동아리 사용자 테스트로 쌓인 데이터를 보고서·성능 비교표에 쓰기 전에 실행합니다.

1. `deidentify_export.sql` 을 1-2 와 같은 방법으로 실행 (Workbench 또는 `source`)
2. 비식별된 사본이 **`taxi_share_export` DB** 에 만들어집니다. 원본 `taxi_share` 는 바뀌지 않습니다.
3. 보고서·발표·조원 공유에는 **`taxi_share_export` 만** 사용합니다. (Workbench 결과 창 → Export 로 CSV 저장)

| 원본 | 비식별 사본에서 |
|---|---|
| 이메일, 비밀번호 해시, 닉네임 | 삭제. 회원은 `U0001` 같은 무작위 번호로 대체 (원래 회원과 연결하는 표는 저장하지 않음) |
| 출발·도착 장소 이름 | 삭제 (사용자가 직접 쓴 글이라 집 위치가 드러날 수 있음) |
| 좌표 | 소수 둘째 자리까지 반올림 (약 1km 구역) |
| 요청·매칭 시각 | 30분 단위로 묶음. 대기시간은 "분" 숫자로만 남김 |
| 동승 스타일, 평점 코멘트, 신고 상세 내용 | 삭제 (자유 입력 글) |
| 성별, 인원, 거리, 요금, 점수, 상태, 평점 숫자, 신고 사유 | 그대로 유지 → 성능 비교표 계산 가능 |

`taxi_share_export.summary_view` 를 조회하면 매칭 성공률, 평균 대기시간, 평균 우회 거리, 요금 절감률이 바로 나옵니다.

---

## 8. 자주 나는 오류

| 증상 | 원인 / 해결 |
|---|---|
| mysql 콘솔에서 `ERROR 1064 ... near 'integration_seed.sql'` | 파일 이름만 입력함 → `source 전체경로` 로 실행 (1-2 방법 B) |
| `Failed to open file ..., error: 2` | 파일 경로가 틀림 → 이클립스 `Properties → Location` 경로 사용, `\` 대신 `/` |
| `Unknown column 'member_type'` (또는 `passenger_count`, `privacy_agreed_at` 등) | DB 가 예전 구조 → `integration_seed.sql` 실행 (또는 1-6) |
| `Duplicate column name` | 시드 파일 실행 후 마이그레이션을 또 실행함 → 무시하거나 `integration_seed.sql` 다시 실행 |
| `Can't DROP 'same_gender_only'` | 이미 반영된 DB → 무시 (1-6 참고) |
| `db.properties 파일을 읽을 수 없습니다` | `Texi` 폴더에 `db.properties` 가 없거나 실행 작업 폴더가 다름 (1-4) |
| `Access denied for user` | `db.properties` 의 아이디·비밀번호가 틀림 |
| `Unknown database 'taxi_share'` | DB 를 안 만듦 → 1-2 |
| `No suitable driver found` | MySQL 드라이버 jar 가 Build Path 에 없음 (1-3 의 3번) |
| `The declared package "Login_API.auth" does not match ...` | 파일 위치가 `src/Login_API/auth/` 가 아님. 패키지 이름과 폴더 경로가 같아야 함 |
| 콘솔 한글이 `???` | Run Configurations → Common → Encoding 을 UTF-8 로 |
