-- =====================================================================
-- 수집 데이터 비식별 처리 (계획서 4주차 서버 B : "수집 데이터를 비식별 처리")
-- =====================================================================
-- 하는 일
--   원본 DB(taxi_share)를 읽어서, 개인을 알아볼 수 있는 정보를 지우거나 뭉갠 "사본"을
--   새 DB(taxi_share_export)에 만든다. 원본은 전혀 바꾸지 않는다.
--   보고서·발표 자료·성능 비교표·조원 공유에는 taxi_share_export 만 사용한다.
--
-- 언제 실행?
--   같은 학과·동아리 사용자 테스트가 끝난 뒤 한 번.
--   다시 실행하면 taxi_share_export 를 지우고 새로 만든다.
--   (회원 번호를 무작위로 다시 섞기 때문에 실행할 때마다 U0001 이 가리키는 사람이 바뀐다.
--    보고서에 쓸 결과는 한 번 실행한 것으로 고정해서 쓸 것)
--
-- [비식별 처리 방법] (개인정보보호위원회 가명정보 처리 가이드라인의 기법을 학생 프로젝트 수준으로 적용)
--   1) 삭제        : 이메일, 비밀번호 해시, 닉네임, 장소 이름, 동승 스타일, 평점 코멘트, 신고 상세 내용
--                    → 직접 식별 정보이거나, 사용자가 자유롭게 쓴 글이라 무엇이 들어 있을지 모르는 칸
--   2) 가명 처리   : 회원·요청·매칭 번호를 무작위 순서의 새 번호로 바꾼다. (회원은 'U0001' 형식)
--                    원래 번호와 새 번호를 연결하는 표는 이 스크립트가 끝나면 사라진다(TEMPORARY 테이블).
--   3) 범주화      : 좌표는 소수 둘째 자리까지 반올림 (약 1km 구역)
--                    시각은 30분 단위로 묶음, 가입일은 "연-월"만 남김
--   4) 그대로 유지 : 성별, 인원, 거리, 요금, 점수, 상태, 평점 숫자, 신고 사유
--                    → 성능 비교표(매칭 성공률, 평균 대기시간, 평균 우회 거리, 요금 절감률) 계산에 필요
--
-- ※ 사용자 수가 아주 적으면(예: 여성 2명) 남은 정보만으로도 누구인지 짐작될 수 있다.
--   보고서에는 개인별 행이 아니라 summary_view 같은 "합계·평균"만 싣는 것을 원칙으로 한다.
--
-- 실행 방법 : MySQL Workbench 에서 열고 ⚡ 전체 실행, 또는 mysql> source 전체경로/deidentify_export.sql
-- 필요 조건 : 원본 taxi_share 가 최신 구조여야 함 (integration_seed.sql 또는 identity_migration.sql 까지 실행된 DB)
-- =====================================================================

SET NAMES utf8mb4;

DROP DATABASE IF EXISTS taxi_share_export;
CREATE DATABASE taxi_share_export DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE taxi_share;


-- =====================================================================
-- 0. 번호 바꾸기 표 (원래 번호 → 새 번호)
--    TEMPORARY 테이블 : 지금 접속(세션)에서만 보이고, 접속을 끊으면 자동으로 사라진다.
--                       → 원래 사람으로 되돌릴 수 있는 열쇠가 어디에도 저장되지 않는다.
--    ORDER BY RAND() : 가입 순서대로 번호를 매기면 "U0001 = 제일 먼저 가입한 조장" 처럼 짐작되므로 무작위로 섞는다.
--
--    MySQL 은 한 쿼리 안에서 같은 TEMPORARY 테이블을 두 번 쓸 수 없다.
--    평점(준 사람·받은 사람)과 신고(신고자·피신고자)는 회원 표가 두 번 필요해서 복사본 tmp_member_map2 를 하나 더 만든다.
-- =====================================================================
DROP TEMPORARY TABLE IF EXISTS tmp_member_map, tmp_member_map2, tmp_request_map, tmp_match_map;

CREATE TEMPORARY TABLE tmp_member_map (PRIMARY KEY (member_id)) AS
SELECT member_id,
       CONCAT('U', LPAD(ROW_NUMBER() OVER (ORDER BY RAND()), 4, '0')) AS anon_id
  FROM member;

CREATE TEMPORARY TABLE tmp_member_map2 (PRIMARY KEY (member_id)) AS
SELECT member_id, anon_id FROM tmp_member_map;

CREATE TEMPORARY TABLE tmp_request_map (PRIMARY KEY (request_id)) AS
SELECT request_id, ROW_NUMBER() OVER (ORDER BY RAND()) AS anon_request_id
  FROM ride_request;

CREATE TEMPORARY TABLE tmp_match_map (PRIMARY KEY (match_id)) AS
SELECT match_id, ROW_NUMBER() OVER (ORDER BY RAND()) AS anon_match_id
  FROM ride_match;


-- =====================================================================
-- 1. 회원
--    삭제 : email, password_hash, nickname, ride_style, 동의 "시각"
--    남김 : 성별(동성 매칭 분석), 회원 유형, 가상 여부, 상태, 평균 평점·개수, 가입 연-월
-- =====================================================================
CREATE TABLE taxi_share_export.anon_member (
    anon_id           CHAR(5)       NOT NULL,                -- 'U0001' 형식 가명
    gender            CHAR(1)       NOT NULL,
    member_type       VARCHAR(5)    NOT NULL,
    identity          VARCHAR(7)    NOT NULL,                -- 신분 STUDENT/GENERAL (정해진 2개 값)
    is_virtual        TINYINT(1)    NOT NULL,                -- 1 = 시뮬레이터·테스트용 가상 회원
    status            VARCHAR(10)   NOT NULL,
    avg_rating        DECIMAL(3,2)  NOT NULL,
    rating_count      INT           NOT NULL,
    location_agreed   TINYINT(1)    NOT NULL,                -- 동의 "시각" 대신 동의 여부만
    joined_month      CHAR(7)       NOT NULL,                -- 가입 날짜 대신 '2026-12' 처럼 연-월만
    PRIMARY KEY (anon_id)
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_member
SELECT mp.anon_id, m.gender, m.member_type, m.identity, m.is_virtual, m.status, m.avg_rating, m.rating_count,
       (m.location_agreed_at IS NOT NULL),
       DATE_FORMAT(m.created_at, '%Y-%m')
  FROM member m
  JOIN tmp_member_map mp ON mp.member_id = m.member_id;


-- =====================================================================
-- 2. 합승 요청
--    삭제 : origin_name, dest_name (사용자가 쓴 장소 이름 → 집 위치가 드러날 수 있음)
--    범주화 : 좌표 ROUND(값, 2) = 약 1km 구역, 출발·요청 시각 = 30분 단위
--    추가 계산 : wait_min = 요청하고 나서 매칭이 잡히기까지 걸린 분 (평균 대기시간 계산용)
--
--    [30분 단위로 묶는 식]
--      UNIX_TIMESTAMP(t)       : 1970년부터 몇 초 지났는지 (정수)
--      FLOOR(초 / 1800) * 1800 : 1800초(30분) 단위로 내림 → 10:47 → 10:30
--      FROM_UNIXTIME(...)      : 다시 날짜·시각으로
-- =====================================================================
CREATE TABLE taxi_share_export.anon_request (
    anon_request_id   INT           NOT NULL,
    anon_member_id    CHAR(5)       NOT NULL,
    origin_lat_zone   DECIMAL(5,2)  NOT NULL,                -- 약 1km 구역
    origin_lng_zone   DECIMAL(5,2)  NOT NULL,
    dest_lat_zone     DECIMAL(5,2)  NOT NULL,
    dest_lng_zone     DECIMAL(5,2)  NOT NULL,
    passenger_count   TINYINT       NOT NULL,
    desired_riders    TINYINT       NOT NULL,
    partner_type      VARCHAR(7)    NOT NULL,                -- 동승자 유형 ANY/STUDENT/GENERAL (학생/일반 매칭 조건)
    ride_pref         VARCHAR(5)    NOT NULL,                -- 탑승 선호 ANY/QUIET/TALK (표출만)
    depart_slot       DATETIME      NOT NULL,                -- 출발 희망 시작 시각 (30분 단위)
    window_min        INT           NOT NULL,                -- 출발 가능 시간 폭 (분)
    max_detour_m      INT           NOT NULL,
    est_distance_m    INT           NULL,                    -- 혼자 탔을 때 예상 거리
    est_fare          INT           NULL,                    -- 혼자 탔을 때 예상 요금 → 요금 절감률 계산용
    status            VARCHAR(10)   NOT NULL,
    requested_slot    DATETIME      NOT NULL,                -- 요청한 시각 (30분 단위)
    wait_min          INT           NULL,                    -- 매칭까지 걸린 분 (매칭 안 됐으면 NULL)
    PRIMARY KEY (anon_request_id)
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_request
SELECT rq.anon_request_id,
       mp.anon_id,
       ROUND(r.origin_lat, 2), ROUND(r.origin_lng, 2),
       ROUND(r.dest_lat, 2),   ROUND(r.dest_lng, 2),
       r.passenger_count, r.desired_riders, r.partner_type, r.ride_pref,
       FROM_UNIXTIME(FLOOR(UNIX_TIMESTAMP(r.depart_from) / 1800) * 1800),
       TIMESTAMPDIFF(MINUTE, r.depart_from, r.depart_until),
       r.max_detour_m, r.est_distance_m, r.est_fare, r.status,
       FROM_UNIXTIME(FLOOR(UNIX_TIMESTAMP(r.created_at) / 1800) * 1800),
       -- 이 요청이 들어간 매칭 중 취소되지 않은 것의 생성 시각 - 요청 시각
       -- (상대가 거절해서 취소된 매칭은 빼고, 실제로 이어진 매칭 기준)
       (SELECT TIMESTAMPDIFF(MINUTE, r.created_at, MIN(rm.created_at))
          FROM match_member mm
          JOIN ride_match rm ON rm.match_id = mm.match_id AND rm.status <> 'CANCELLED'
         WHERE mm.request_id = r.request_id)
  FROM ride_request r
  JOIN tmp_request_map rq ON rq.request_id = r.request_id
  JOIN tmp_member_map  mp ON mp.member_id  = r.member_id;


-- =====================================================================
-- 3. 매칭 (택시 한 대)
--    범주화 : 생성 시각 30분 단위, 완료 시각 대신 "탑승~완료까지 걸린 분"
-- =====================================================================
CREATE TABLE taxi_share_export.anon_match (
    anon_match_id     INT           NOT NULL,
    status            VARCHAR(10)   NOT NULL,
    match_score       DECIMAL(5,2)  NULL,
    total_distance_m  INT           NULL,
    total_fare        INT           NULL,
    matched_slot      DATETIME      NOT NULL,
    ride_min          INT           NULL,                    -- 매칭 ~ 완료까지 분 (완료 전이면 NULL)
    PRIMARY KEY (anon_match_id)
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_match
SELECT mt.anon_match_id, rm.status, rm.match_score, rm.total_distance_m, rm.total_fare,
       FROM_UNIXTIME(FLOOR(UNIX_TIMESTAMP(rm.created_at) / 1800) * 1800),
       TIMESTAMPDIFF(MINUTE, rm.created_at, rm.completed_at)
  FROM ride_match rm
  JOIN tmp_match_map mt ON mt.match_id = rm.match_id;


-- =====================================================================
-- 4. 매칭 참여자 : 숫자 정보는 모두 유지 (우회 거리·분담 요금이 성능 비교의 핵심)
-- =====================================================================
CREATE TABLE taxi_share_export.anon_match_member (
    anon_match_id     INT           NOT NULL,
    anon_request_id   INT           NOT NULL,
    anon_member_id    CHAR(5)       NOT NULL,
    pickup_order      TINYINT       NOT NULL,
    dropoff_order     TINYINT       NOT NULL,
    own_distance_m    INT           NOT NULL,
    detour_m          INT           NOT NULL,
    match_score       DECIMAL(5,2)  NULL,
    fare_share        INT           NOT NULL,
    response          VARCHAR(10)   NOT NULL,
    PRIMARY KEY (anon_match_id, anon_request_id)
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_match_member
SELECT mt.anon_match_id, rq.anon_request_id, mp.anon_id,
       mm.pickup_order, mm.dropoff_order, mm.own_distance_m, mm.detour_m,
       mm.match_score, mm.fare_share, mm.response
  FROM match_member mm
  JOIN tmp_match_map   mt ON mt.match_id   = mm.match_id
  JOIN tmp_request_map rq ON rq.request_id = mm.request_id
  JOIN tmp_member_map  mp ON mp.member_id  = mm.member_id;


-- =====================================================================
-- 5. 평점 : 코멘트 삭제, 날짜만 남김
-- =====================================================================
CREATE TABLE taxi_share_export.anon_rating (
    anon_match_id     INT           NOT NULL,
    rater_id          CHAR(5)       NOT NULL,
    ratee_id          CHAR(5)       NOT NULL,
    score             TINYINT       NOT NULL,
    rated_date        DATE          NOT NULL
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_rating
SELECT mt.anon_match_id, a.anon_id, b.anon_id, rt.score, DATE(rt.created_at)
  FROM rating rt
  JOIN tmp_match_map   mt ON mt.match_id  = rt.match_id
  JOIN tmp_member_map  a  ON a.member_id  = rt.rater_id
  JOIN tmp_member_map2 b  ON b.member_id  = rt.ratee_id;


-- =====================================================================
-- 6. 신고 : 상세 내용(detail) 삭제, 사유·처리 상태만
-- =====================================================================
CREATE TABLE taxi_share_export.anon_report (
    anon_match_id     INT           NOT NULL,
    reporter_id       CHAR(5)       NOT NULL,
    reported_id       CHAR(5)       NOT NULL,
    reason            VARCHAR(20)   NOT NULL,
    status            VARCHAR(10)   NOT NULL,
    reported_date     DATE          NOT NULL
) ENGINE=InnoDB;

INSERT INTO taxi_share_export.anon_report
SELECT mt.anon_match_id, a.anon_id, b.anon_id, rp.reason, rp.status, DATE(rp.created_at)
  FROM report rp
  JOIN tmp_match_map   mt ON mt.match_id  = rp.match_id
  JOIN tmp_member_map  a  ON a.member_id  = rp.reporter_id
  JOIN tmp_member_map2 b  ON b.member_id  = rp.reported_id;


-- 번호 바꾸기 표 즉시 삭제 (접속을 끊어도 사라지지만, 명시적으로 지워서 확실히 한다)
DROP TEMPORARY TABLE IF EXISTS tmp_member_map, tmp_member_map2, tmp_request_map, tmp_match_map;


-- =====================================================================
-- 7. 성능 비교표용 요약 (보고서에는 이 결과만 싣는 것을 권장)
--    데이터구분 : 실제 사용자 테스트 / 가상(시뮬레이터·테스트 코드) / 전체
--
--    [지표 정의]
--     매칭성공률(%)     = 끝난 요청(대기중 제외) 중 MATCHED 로 끝난 비율
--     평균대기시간(분)   = 요청 → 매칭까지 걸린 시간의 평균 (매칭된 요청만)
--     평균우회거리(m)   = 합승 때문에 늘어난 거리의 평균 (취소되지 않은 매칭의 참여자)
--     요금절감률(%)     = 1 - (실제 낸 분담 요금 합 / 혼자 탔을 때 예상 요금 합)
-- =====================================================================
CREATE VIEW taxi_share_export.request_base_view AS
SELECT IF(m.is_virtual = 1, '가상', '실제 사용자')         AS user_type,
       r.anon_request_id, r.status, r.wait_min, r.est_fare,
       mm.detour_m, mm.fare_share
  FROM taxi_share_export.anon_request r
  JOIN taxi_share_export.anon_member  m ON m.anon_id = r.anon_member_id
  LEFT JOIN (taxi_share_export.anon_match_member mm
             JOIN taxi_share_export.anon_match am
               ON am.anon_match_id = mm.anon_match_id AND am.status <> 'CANCELLED')
         ON mm.anon_request_id = r.anon_request_id;

CREATE VIEW taxi_share_export.summary_view AS
SELECT IFNULL(user_type, '전체')                                                  AS 데이터구분,
       COUNT(*)                                                                    AS 요청수,
       ROUND(100 * SUM(status = 'MATCHED') / NULLIF(SUM(status <> 'WAITING'), 0), 1) AS `매칭성공률(%)`,
       ROUND(AVG(wait_min), 1)                                                      AS `평균대기시간(분)`,
       ROUND(AVG(detour_m), 0)                                                      AS `평균우회거리(m)`,
       ROUND(100 * (1 - SUM(CASE WHEN fare_share IS NOT NULL AND est_fare IS NOT NULL THEN fare_share END)
                      / NULLIF(SUM(CASE WHEN fare_share IS NOT NULL AND est_fare IS NOT NULL THEN est_fare END), 0)), 1)
                                                                                    AS `요금절감률(%)`
  FROM taxi_share_export.request_base_view
 GROUP BY user_type WITH ROLLUP;       -- WITH ROLLUP : 그룹별 합계 아래에 "전체" 합계 줄을 하나 더 만든다


-- =====================================================================
-- 8. 확인용 쿼리 (실행 결과 창에서 확인)
-- =====================================================================

-- (1) 원본과 사본의 행 수가 같아야 정상
SELECT '회원' AS 표, (SELECT COUNT(*) FROM taxi_share.member) AS 원본, (SELECT COUNT(*) FROM taxi_share_export.anon_member) AS 사본
UNION ALL SELECT '요청', (SELECT COUNT(*) FROM taxi_share.ride_request), (SELECT COUNT(*) FROM taxi_share_export.anon_request)
UNION ALL SELECT '매칭', (SELECT COUNT(*) FROM taxi_share.ride_match),   (SELECT COUNT(*) FROM taxi_share_export.anon_match)
UNION ALL SELECT '참여자', (SELECT COUNT(*) FROM taxi_share.match_member), (SELECT COUNT(*) FROM taxi_share_export.anon_match_member)
UNION ALL SELECT '평점', (SELECT COUNT(*) FROM taxi_share.rating),       (SELECT COUNT(*) FROM taxi_share_export.anon_rating)
UNION ALL SELECT '신고', (SELECT COUNT(*) FROM taxi_share.report),       (SELECT COUNT(*) FROM taxi_share_export.anon_report);

-- (2) 사본에 개인정보 컬럼이 하나도 없어야 정상 → 0행
SELECT table_name, column_name
  FROM information_schema.columns
 WHERE table_schema = 'taxi_share_export'
   AND column_name IN ('email', 'password_hash', 'nickname', 'origin_name', 'dest_name',
                       'ride_style', 'comment', 'detail', 'member_id', 'request_id', 'match_id');

-- (3) 성능 비교표
SELECT * FROM taxi_share_export.summary_view;
