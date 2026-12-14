-- =====================================================================
-- 동승 스타일(ride_style) 컬럼 추가 (통합 6단계: 프로필 화면)
-- =====================================================================
-- schema.sql + 다른 마이그레이션으로 DB 를 만든 경우에만 실행하면 된다.
-- integration_seed.sql 로 초기화한 DB 에는 이미 이 컬럼이 있으므로 실행할 필요 없다.
--
-- MySQL 은 "ADD COLUMN IF NOT EXISTS" 를 지원하지 않아서,
-- information_schema 로 컬럼이 있는지 먼저 확인한 뒤 없을 때만 ALTER 를 실행한다.
-- → 여러 번 실행해도 오류가 나지 않는다.
-- =====================================================================

USE taxi_share;

SET @has_col := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'taxi_share' AND TABLE_NAME = 'member' AND COLUMN_NAME = 'ride_style'
);

SET @ddl := IF(@has_col = 0,
    'ALTER TABLE member ADD COLUMN ride_style VARCHAR(100) NULL COMMENT ''나의 동승 스타일'' AFTER location_agreed_at',
    'SELECT ''ride_style 컬럼이 이미 있습니다.'' AS 안내');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 확인용
-- SELECT member_id, nickname, ride_style FROM member;
