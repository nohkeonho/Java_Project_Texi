-- =====================================================================
-- 택시 합승 앱 - 사용자 테스트 데이터 비식별 사본 만들기 (계획서 4주차 서버 B)
-- =====================================================================
-- 소규모 사용자 테스트(같은 학과·동아리)가 끝난 뒤, 결과 분석·보고서에 쓸 데이터를 만든다.
--
-- [하는 일]
--  원본 DB(taxi_share)는 그대로 두고, 개인을 알아볼 수 없게 바꾼 사본 DB(taxi_share_anon)를 새로 만든다.
--  다시 실행하면 taxi_share_anon 을 지우고 새로 만든다. (원본은 절대 바꾸지 않는다)
--
-- [바꾸는 방법]
--  ┌──────────────────────────┬────────────────────────────────────────────────┐
--  │ 원본                      │ 사본                                             │
--  ├──────────────────────────┼────────────────────────────────────────────────┤
--  │ 회원·요청·매칭 번호        │ 1번부터 새로 매김 (원본 번호와 연결 불가)            │
--  │ 이메일·비밀번호·닉네임      │ 지움                                              │
--  │ 동승 스타일(자유 입력)      │ 지움                                              │
--  │ 평점 코멘트·신고 내용(자유) │ 지움 (이름·전화번호 등을 적었을 수 있으므로)          │
--  │ 장소 이름                 │ 시연 장소 7곳만 그대로, 나머지는 '기타 장소'          │
--  │ 좌표                      │ 소수 셋째 자리까지만 (약 100m 단위)                │
--  │ 날짜·시각                 │ "테스트 시작 후 몇 분" 으로 (실제 날짜를 지움)        │
--  │ 동의 시각                 │ 동의했는지(1/0)만                                  │
--  └──────────────────────────┴────────────────────────────────────────────────┘
--  남기는 것: 성별(동성 매칭 분석용), 가상 회원 여부, 상태, 평점 평균·개수, 인원, 거리, 요금, 점수, 응답
--           + (4주차) 회원 유형, 신분(학생/일반), 동승인원, 동승자 유형, 탑승 선호, 즐겨찾기 "개수"
--  즐겨찾기 장소(별칭·장소·좌표)는 집·학교 위치가 그대로 드러나므로 사본에 옮기지 않고 회원별 개수만 남긴다.
--
-- [실행] MySQL Command Line Client:  source C:/경로/Texi/anonymize.sql
--        (원본 DB 에 접근할 수 있는 계정으로 실행. 맨 아래 "확인" 결과가 모두 0 이어야 한다)
--
-- [주의]
--  - 참여자가 적으면 성별·시각만으로도 누구인지 짐작할 수 있다. 보고서에는 개별 행이 아니라
--    합계·평균 같은 집계 값만 싣는다.
--  - 분석이 끝나면 원본 DB 의 실제 사용자 데이터는 지우거나 integration_seed.sql 로 초기화한다.
--    (계획서: 개인정보 동의서 인원 확인과 함께 예비 기간까지 정리)
-- =====================================================================

SET NAMES utf8mb4;

-- 기준 시각(테스트 시작): 실제 사용자(가상 회원이 아닌)의 첫 합승 요청 시각.
-- 실제 사용자가 없으면 원본의 첫 요청 시각, 그것도 없으면 지금.
SET @t0 = (SELECT MIN(r.created_at)
             FROM taxi_share.ride_request r
             JOIN taxi_share.member m ON m.member_id = r.member_id
            WHERE m.is_virtual = 0);
SET @t0 = COALESCE(@t0, (SELECT MIN(created_at) FROM taxi_share.ride_request), NOW());

DROP DATABASE IF EXISTS taxi_share_anon;
CREATE DATABASE taxi_share_anon DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE taxi_share_anon;

-- ---------------------------------------------------------------------
-- 1) 번호 바꾸기 표 (원본 번호 → 새 번호). TEMPORARY 라서 이 접속이 끝나면 저절로 사라진다.
--    → 사본 DB 에는 원본 번호가 남지 않는다.
-- ---------------------------------------------------------------------
CREATE TEMPORARY TABLE map_member AS
SELECT member_id AS old_id, ROW_NUMBER() OVER (ORDER BY created_at, member_id) AS new_id
  FROM taxi_share.member;
CREATE TEMPORARY TABLE map_request AS
SELECT request_id AS old_id, ROW_NUMBER() OVER (ORDER BY created_at, request_id) AS new_id
  FROM taxi_share.ride_request;
CREATE TEMPORARY TABLE map_match AS
SELECT match_id AS old_id, ROW_NUMBER() OVER (ORDER BY created_at, match_id) AS new_id
  FROM taxi_share.ride_match;
-- TEMPORARY 테이블은 한 쿼리에서 두 번 쓸 수 없어서(MySQL 제한), 두 번 필요한 회원 표는 하나 더 만든다
CREATE TEMPORARY TABLE map_member2 AS SELECT * FROM map_member;

-- 그대로 두어도 되는 장소 이름 (시연용 공공장소). 나머지는 '기타 장소'
CREATE TEMPORARY TABLE known_place (name VARCHAR(100) PRIMARY KEY);
INSERT INTO known_place VALUES
    ('선문대학교 정문 앞'), ('선문대 기숙사 앞'), ('천안종합버스터미널 앞'),
    ('천안역 동부광장 앞'), ('천안역 서부광장 앞'), ('천안아산역 앞'), ('탕정역 앞');
CREATE TEMPORARY TABLE known_place2 AS SELECT * FROM known_place;   -- 출발지·도착지 두 번 쓰기 위한 복사본

-- ---------------------------------------------------------------------
-- 2) 회원
-- ---------------------------------------------------------------------
CREATE TABLE member_anon (
    member_no        INT          NOT NULL PRIMARY KEY,   -- 새 번호
    gender           CHAR(1)      NOT NULL,
    member_type      VARCHAR(5)   NOT NULL,                -- USER / ADMIN (4주차)
    identity         VARCHAR(7)   NOT NULL,                -- STUDENT / GENERAL (학생/일반, 정해진 2개 값이라 개인 식별 불가)
    is_virtual       TINYINT(1)   NOT NULL,
    status           VARCHAR(10)  NOT NULL,
    avg_rating       DECIMAL(3,2) NOT NULL,
    rating_count     INT          NOT NULL,
    privacy_agreed   TINYINT(1)   NOT NULL,                -- 동의 여부만 (시각은 지움)
    location_agreed  TINYINT(1)   NOT NULL,
    has_ride_style   TINYINT(1)   NOT NULL,                -- 내용은 지우고 "적었는지" 만
    favorite_count   TINYINT      NOT NULL,                -- 즐겨찾기 개수만 (장소·별칭은 지움, 4주차)
    joined_min       INT          NOT NULL                 -- 테스트 시작 기준 가입 시점(분). 음수 = 시작 전 가입
);
INSERT INTO member_anon
SELECT mm.new_id, m.gender, m.member_type, m.identity, m.is_virtual, m.status, m.avg_rating, m.rating_count,
       m.privacy_agreed_at IS NOT NULL, m.location_agreed_at IS NOT NULL,
       m.ride_style IS NOT NULL AND m.ride_style <> '',
       (SELECT COUNT(*) FROM taxi_share.favorite_place f WHERE f.member_id = m.member_id),
       TIMESTAMPDIFF(MINUTE, @t0, m.created_at)
  FROM taxi_share.member m
  JOIN map_member mm ON mm.old_id = m.member_id;

-- ---------------------------------------------------------------------
-- 3) 합승 요청
-- ---------------------------------------------------------------------
CREATE TABLE ride_request_anon (
    request_no       INT          NOT NULL PRIMARY KEY,
    member_no        INT          NOT NULL,
    origin_name      VARCHAR(100) NOT NULL,
    origin_lat       DECIMAL(6,3) NOT NULL,    -- 약 100m 단위
    origin_lng       DECIMAL(6,3) NOT NULL,
    dest_name        VARCHAR(100) NOT NULL,
    dest_lat         DECIMAL(6,3) NOT NULL,
    dest_lng         DECIMAL(6,3) NOT NULL,
    passenger_count  TINYINT      NOT NULL,
    desired_riders   TINYINT      NOT NULL,    -- 동승인원 (4주차)
    partner_type     VARCHAR(7)   NOT NULL,    -- 동승자 유형 ANY/STUDENT/GENERAL (정해진 3개 값이라 개인정보 아님)
    ride_pref        VARCHAR(5)   NOT NULL,    -- 탑승 선호 ANY/QUIET/TALK (정해진 3개 값이라 개인정보 아님)
    depart_from_min  INT          NOT NULL,    -- 테스트 시작 기준 (분)
    window_min       INT          NOT NULL,    -- 출발 가능 시간 폭 (분)
    est_distance_m   INT          NULL,
    est_fare         INT          NULL,
    status           VARCHAR(10)  NOT NULL,
    created_min      INT          NOT NULL
);
INSERT INTO ride_request_anon
SELECT mr.new_id, mm.new_id,
       IF(ko.name IS NULL, '기타 장소', r.origin_name), ROUND(r.origin_lat, 3), ROUND(r.origin_lng, 3),
       IF(kd.name IS NULL, '기타 장소', r.dest_name),   ROUND(r.dest_lat, 3),   ROUND(r.dest_lng, 3),
       r.passenger_count, r.desired_riders, r.partner_type, r.ride_pref,
       TIMESTAMPDIFF(MINUTE, @t0, r.depart_from),
       TIMESTAMPDIFF(MINUTE, r.depart_from, r.depart_until),
       r.est_distance_m, r.est_fare, r.status,
       TIMESTAMPDIFF(MINUTE, @t0, r.created_at)
  FROM taxi_share.ride_request r
  JOIN map_request mr ON mr.old_id = r.request_id
  JOIN map_member  mm ON mm.old_id = r.member_id
  LEFT JOIN known_place  ko ON ko.name = r.origin_name
  LEFT JOIN known_place2 kd ON kd.name = r.dest_name;

-- ---------------------------------------------------------------------
-- 4) 매칭
-- ---------------------------------------------------------------------
CREATE TABLE ride_match_anon (
    match_no          INT          NOT NULL PRIMARY KEY,
    status            VARCHAR(10)  NOT NULL,
    match_score       DECIMAL(5,2) NULL,
    total_distance_m  INT          NULL,
    total_fare        INT          NULL,
    created_min       INT          NOT NULL,
    completed_min     INT          NULL
);
INSERT INTO ride_match_anon
SELECT mt.new_id, x.status, x.match_score, x.total_distance_m, x.total_fare,
       TIMESTAMPDIFF(MINUTE, @t0, x.created_at),
       IF(x.completed_at IS NULL, NULL, TIMESTAMPDIFF(MINUTE, @t0, x.completed_at))
  FROM taxi_share.ride_match x
  JOIN map_match mt ON mt.old_id = x.match_id;

CREATE TABLE match_member_anon (
    match_no        INT          NOT NULL,
    request_no      INT          NOT NULL,
    member_no       INT          NOT NULL,
    pickup_order    TINYINT      NOT NULL,
    dropoff_order   TINYINT      NOT NULL,
    own_distance_m  INT          NOT NULL,
    detour_m        INT          NOT NULL,
    match_score     DECIMAL(5,2) NULL,
    fare_share      INT          NOT NULL,
    response        VARCHAR(10)  NOT NULL,
    PRIMARY KEY (match_no, request_no)
);
INSERT INTO match_member_anon
SELECT mt.new_id, mr.new_id, mm.new_id, x.pickup_order, x.dropoff_order,
       x.own_distance_m, x.detour_m, x.match_score, x.fare_share, x.response
  FROM taxi_share.match_member x
  JOIN map_match   mt ON mt.old_id = x.match_id
  JOIN map_request mr ON mr.old_id = x.request_id
  JOIN map_member  mm ON mm.old_id = x.member_id;

-- ---------------------------------------------------------------------
-- 5) 평점·신고 (자유 입력 내용은 옮기지 않는다)
-- ---------------------------------------------------------------------
CREATE TABLE rating_anon (
    match_no     INT       NOT NULL,
    rater_no     INT       NOT NULL,
    ratee_no     INT       NOT NULL,
    score        TINYINT   NOT NULL,
    had_comment  TINYINT(1) NOT NULL,
    created_min  INT       NOT NULL
);
INSERT INTO rating_anon
SELECT mt.new_id, a.new_id, b.new_id, x.score, x.comment IS NOT NULL AND x.comment <> '',
       TIMESTAMPDIFF(MINUTE, @t0, x.created_at)
  FROM taxi_share.rating x
  JOIN map_match   mt ON mt.old_id = x.match_id
  JOIN map_member  a  ON a.old_id  = x.rater_id
  JOIN map_member2 b  ON b.old_id  = x.ratee_id;

CREATE TABLE report_anon (
    match_no      INT         NOT NULL,
    reporter_no   INT         NOT NULL,
    reported_no   INT         NOT NULL,
    reason        VARCHAR(20) NOT NULL,   -- 사유 코드만 (NO_SHOW, ABUSE ...)
    status        VARCHAR(10) NOT NULL,
    created_min   INT         NOT NULL
);
INSERT INTO report_anon
SELECT mt.new_id, a.new_id, b.new_id, x.reason, x.status, TIMESTAMPDIFF(MINUTE, @t0, x.created_at)
  FROM taxi_share.report x
  JOIN map_match   mt ON mt.old_id = x.match_id
  JOIN map_member  a  ON a.old_id  = x.reporter_id
  JOIN map_member2 b  ON b.old_id  = x.reported_id;

DROP TEMPORARY TABLE map_member, map_member2, map_request, map_match, known_place, known_place2;

-- =====================================================================
-- 확인 (모두 0 이어야 정상)
-- =====================================================================
-- (1) 사본에 개인정보 이름의 칸이 남아 있는지
SELECT COUNT(*) AS `남은 개인정보 칸 (0 이어야 함)`
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = 'taxi_share_anon'
   AND COLUMN_NAME IN ('email', 'password_hash', 'nickname', 'ride_style', 'comment', 'detail',
                       'member_id', 'request_id', 'match_id', 'alias', 'place_name');

-- (2) 글자 칸에 이메일 모양(@)이 남아 있는지
SELECT (SELECT COUNT(*) FROM ride_request_anon WHERE origin_name LIKE '%@%' OR dest_name LIKE '%@%')
       AS `이메일 모양 글자 (0 이어야 함)`;

-- (3) 시연 장소가 아닌 장소 이름이 남아 있는지
SELECT COUNT(*) AS `알 수 없는 장소 이름 (0 이어야 함)`
  FROM ride_request_anon
 WHERE origin_name NOT IN ('기타 장소', '선문대학교 정문 앞', '선문대 기숙사 앞', '천안종합버스터미널 앞',
                           '천안역 동부광장 앞', '천안역 서부광장 앞', '천안아산역 앞', '탕정역 앞')
    OR dest_name   NOT IN ('기타 장소', '선문대학교 정문 앞', '선문대 기숙사 앞', '천안종합버스터미널 앞',
                           '천안역 동부광장 앞', '천안역 서부광장 앞', '천안아산역 앞', '탕정역 앞');

-- (4) 옮긴 행 수 비교 (원본과 같아야 정상, 0 이 아니라 "같은 숫자" 인지 본다)
SELECT 'member'       AS 표, (SELECT COUNT(*) FROM taxi_share.member)       AS 원본, (SELECT COUNT(*) FROM member_anon)       AS 사본
UNION ALL SELECT 'ride_request', (SELECT COUNT(*) FROM taxi_share.ride_request), (SELECT COUNT(*) FROM ride_request_anon)
UNION ALL SELECT 'ride_match',   (SELECT COUNT(*) FROM taxi_share.ride_match),   (SELECT COUNT(*) FROM ride_match_anon)
UNION ALL SELECT 'match_member', (SELECT COUNT(*) FROM taxi_share.match_member), (SELECT COUNT(*) FROM match_member_anon)
UNION ALL SELECT 'rating',       (SELECT COUNT(*) FROM taxi_share.rating),       (SELECT COUNT(*) FROM rating_anon)
UNION ALL SELECT 'report',       (SELECT COUNT(*) FROM taxi_share.report),       (SELECT COUNT(*) FROM report_anon);

-- [분석 예시] 실제 사용자(가상 회원 제외)의 매칭 성공률
-- SELECT AVG(r.status = 'MATCHED') AS 매칭_성공률
--   FROM ride_request_anon r JOIN member_anon m ON m.member_no = r.member_no
--  WHERE m.is_virtual = 0;
