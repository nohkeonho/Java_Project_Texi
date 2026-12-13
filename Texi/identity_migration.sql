-- =====================================================================
-- 학생/일반 매칭 조건 마이그레이션  (week4_migration.sql 다음에 실행)
-- =====================================================================
-- ⚠ integration_seed.sql 을 넣었다면 실행하지 않는다. (시드에 이미 들어 있음)
--   빈 DB 로 개발할 때만: schema.sql → consent → ride → gender → ride_style → week4 → 이 파일 순서. 한 번만 실행.
--
-- [바뀌는 것]
--  1) member.identity       : 회원 신분 (STUDENT=학생, GENERAL=일반). 회원가입 화면에서 본인이 고른다.
--  2) ride_request.partner_type : 동승자 유형 (ANY=상관없음, STUDENT=학생만, GENERAL=일반만) = 매칭 조건
--     → 서로의 조건을 모두 만족해야 후보·매칭이 된다. (RideRequestDAO.findCandidates, RideMatchDAO, 알고리즘)
--  3) ride_request.ride_pref (조용히/대화) 삭제 : 팀 결정으로 "탑승 선호" 를 학생/일반 조건으로 바꿈.
--     "조용히 갈래요" 같은 내용은 회원의 동승 스타일(ride_style)로 계속 적을 수 있다.
--
-- partner_type 과 identity 의 값 이름(STUDENT/GENERAL)을 똑같이 만든 이유:
--   SQL 에서 "o.partner_type = m.identity" 처럼 바로 비교할 수 있기 때문.
-- =====================================================================
USE taxi_share;

ALTER TABLE member
    ADD COLUMN identity ENUM('STUDENT','GENERAL') NOT NULL DEFAULT 'GENERAL'
        COMMENT '신분: STUDENT=학생, GENERAL=일반 (자기 신고)'
        AFTER member_type;

ALTER TABLE ride_request
    ADD COLUMN partner_type ENUM('ANY','STUDENT','GENERAL') NOT NULL DEFAULT 'ANY'
        COMMENT '동승자 유형 = 매칭 조건: ANY=상관없음, STUDENT=학생만, GENERAL=일반만'
        AFTER desired_riders,
    DROP COLUMN ride_pref;
