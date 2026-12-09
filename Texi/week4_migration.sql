-- =====================================================================
-- 4주차 DB 변경 : 회원 유형 / 동승인원·탑승 선호 유형 / 즐겨찾기 장소
-- (schema.sql + 기존 마이그레이션들을 실행한 DB 에서, 이 파일을 한 번만 실행)
-- ※ integration_seed.sql 에는 이 내용이 이미 들어 있으므로, 시드 파일로 DB 를 새로 만들었다면 실행하지 않는다.
-- =====================================================================
-- 바뀌는 점
--  1) member.member_type        : 일반(USER) / 관리자(ADMIN). 기존 회원은 모두 USER 가 된다.
--  2) ride_request.desired_riders : 동승인원 = 나 포함 택시 전체 희망 인원 (2~4명)
--     ride_request.ride_pref      : 탑승 선호 유형 (상관없음 / 조용히 / 대화 OK) → 매칭 결과 화면에 표출
--     - 기존 passenger_count 는 그대로 "내 일행 수(1~3명)"
--     - 규칙: passenger_count < desired_riders  (내 일행만으로 꽉 차면 합승 상대가 못 탄다)
--  3) favorite_place 테이블 : 회원당 최대 5개 (개수 제한은 FavoritePlaceDAO 가 검사)
--
--  * 모두 DEFAULT 값을 주고 추가하므로 기존 데이터와 기존 INSERT SQL 은 그대로 동작한다.
--    desired_riders 기본값 4 = 좌석이 허락하는 만큼 → 이전과 똑같은 매칭 결과
-- =====================================================================

USE taxi_share;

-- 1) 회원 유형
ALTER TABLE member
    ADD COLUMN member_type ENUM('USER','ADMIN') NOT NULL DEFAULT 'USER'
        COMMENT '회원 유형: USER=일반, ADMIN=관리자'
        AFTER gender;

-- 2) 합승 요청 : 동승인원 + 탑승 선호 유형
ALTER TABLE ride_request
    ADD COLUMN desired_riders TINYINT NOT NULL DEFAULT 4
        COMMENT '동승인원: 나 포함 택시 전체 희망 인원 (2~4명)'
        AFTER passenger_count,
    ADD COLUMN ride_pref ENUM('ANY','QUIET','TALK') NOT NULL DEFAULT 'ANY'
        COMMENT '탑승 선호 유형: ANY=상관없음, QUIET=조용히, TALK=대화 OK'
        AFTER desired_riders,
    ADD CONSTRAINT chk_req_desired CHECK (desired_riders BETWEEN 2 AND 4),
    ADD CONSTRAINT chk_req_desired_gt_pax CHECK (passenger_count < desired_riders);

-- 3) 즐겨찾기 장소
CREATE TABLE IF NOT EXISTS favorite_place (
    favorite_id  BIGINT        NOT NULL AUTO_INCREMENT,
    member_id    BIGINT        NOT NULL,
    alias        VARCHAR(20)   NOT NULL,                 -- 별칭 (예: '집', '학교')
    place_name   VARCHAR(100)  NOT NULL,                 -- 구역 이름 (예: '선문대 기숙사 앞') - 정확한 주소 저장 금지
    lat          DECIMAL(9,6)  NOT NULL,
    lng          DECIMAL(9,6)  NOT NULL,
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (favorite_id),
    -- 같은 회원 안에서 별칭 중복 금지. (member_id 가 맨 앞이라 "회원별 목록 조회" 인덱스 역할도 한다)
    UNIQUE KEY uk_fav_member_alias (member_id, alias),
    -- ON DELETE CASCADE : 회원 행이 삭제되면 그 회원의 즐겨찾기도 같이 지워진다.
    CONSTRAINT fk_fav_member FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE CASCADE,
    CONSTRAINT chk_fav_lat CHECK (lat BETWEEN -90 AND 90),
    CONSTRAINT chk_fav_lng CHECK (lng BETWEEN -180 AND 180)
) ENGINE=InnoDB;
-- ※ "최대 5개"는 CHECK 로 표현할 수 없다. (CHECK 는 한 행 안의 값만 볼 수 있고, 다른 행의 개수는 못 센다)
--   그래서 FavoritePlaceDAO.insert() 가 회원 행을 잠근 뒤 개수를 세서 막는다.

-- 관리자 지정 예시 (필요할 때 주석을 풀고 번호를 바꿔 실행)
-- UPDATE member SET member_type = 'ADMIN' WHERE member_id = 1;

-- 확인용
-- SELECT member_id, nickname, member_type FROM member;
-- SELECT request_id, passenger_count, desired_riders, ride_pref, status FROM ride_request;
-- SELECT * FROM favorite_place;
