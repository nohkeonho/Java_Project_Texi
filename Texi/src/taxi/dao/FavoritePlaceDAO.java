package taxi.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import taxi.db.DBConnection;
import taxi.model.FavoritePlace;

/**
 * favorite_place 테이블(즐겨찾기 장소)을 다루는 DAO.
 *
 * [규칙]
 *  - 회원 한 명당 최대 5개 (MAX_PER_MEMBER). 6번째 저장은 거부한다.
 *  - 같은 회원 안에서 별칭은 겹칠 수 없다. ("집"이 두 개면 헷갈리니까) → DB 의 UNIQUE 로도 막혀 있다.
 *  - 다른 사람의 즐겨찾기는 지울 수 없다. (delete 에 memberId 를 같이 받는 이유)
 *
 * [예외 사용 규칙] RideRequestDAO 와 똑같이 나눴다. 화면에서는 getMessage() 를 그대로 보여 주면 된다.
 *  - IllegalArgumentException : 입력값이 잘못됨 (별칭 비어 있음, 좌표 범위 밖 등)
 *  - IllegalStateException    : 지금 상태에서 불가 (이미 5개, 별칭 중복, 없는 회원)
 *  - SQLException             : DB 연결·쿼리 오류
 */
public class FavoritePlaceDAO {

    /** 회원 1명이 저장할 수 있는 즐겨찾기 최대 개수 */
    public static final int MAX_PER_MEMBER = 5;

    /** 별칭 최대 길이 (DB 의 VARCHAR(20) 과 맞춤) */
    public static final int MAX_ALIAS_LENGTH = 20;

    /** 구역 이름 최대 길이 (DB 의 VARCHAR(100) 과 맞춤. ride_request.origin_name 과 같은 크기) */
    public static final int MAX_PLACE_NAME_LENGTH = 100;

    /**
     * 즐겨찾기 추가. 새로 만들어진 favorite_id 를 돌려준다.
     *
     * [왜 트랜잭션 + FOR UPDATE 인가?]
     *  "개수 세기(SELECT COUNT) → 5개 미만이면 INSERT" 를 그냥 하면,
     *  4개인 상태에서 "추가" 버튼을 거의 동시에 두 번 누를 때 두 요청 모두 "4개니까 OK" 로 판단해서 6개가 될 수 있다.
     *  그래서 회원 행(member)을 FOR UPDATE 로 먼저 잠근다.
     *  → 두 번째 요청은 첫 번째가 commit 할 때까지 기다렸다가, 그 다음에 개수를 세므로 5개가 정확히 지켜진다.
     *  (RideRequestDAO.insert 의 중복 요청 방지와 같은 방법)
     */
    public long insert(FavoritePlace f) throws SQLException {
        validate(f);
        String alias = f.getAlias().trim();
        String placeName = f.getPlaceName().trim();

        String lockSql = "SELECT member_id FROM member WHERE member_id = ? FOR UPDATE";
        String countSql = "SELECT COUNT(*) FROM favorite_place WHERE member_id = ?";
        String aliasSql = "SELECT 1 FROM favorite_place WHERE member_id = ? AND alias = ?";
        String insertSql = "INSERT INTO favorite_place (member_id, alias, place_name, lat, lng) VALUES (?, ?, ?, ?, ?)";

        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);   // 트랜잭션 시작
            try {
                // 1) 회원 행 잠금 (없는 회원이면 거부)
                try (PreparedStatement ps = con.prepareStatement(lockSql)) {
                    ps.setLong(1, f.getMemberId());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalStateException("존재하지 않는 회원입니다.");
                        }
                    }
                }

                // 2) 개수 확인 : 이미 5개면 6번째는 거부
                try (PreparedStatement ps = con.prepareStatement(countSql)) {
                    ps.setLong(1, f.getMemberId());
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) >= MAX_PER_MEMBER) {
                            throw new IllegalStateException("즐겨찾기는 최대 " + MAX_PER_MEMBER
                                    + "개까지 저장할 수 있습니다. 기존 장소를 삭제한 뒤 추가해 주세요.");
                        }
                    }
                }

                // 3) 별칭 중복 확인 (DB UNIQUE 로도 막히지만, 먼저 확인하면 알아보기 쉬운 메시지를 줄 수 있다)
                try (PreparedStatement ps = con.prepareStatement(aliasSql)) {
                    ps.setLong(1, f.getMemberId());
                    ps.setString(2, alias);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            throw new IllegalStateException("'" + alias + "' 별칭이 이미 있습니다. 다른 이름을 써 주세요.");
                        }
                    }
                }

                // 4) 저장
                long favoriteId;
                try (PreparedStatement ps = con.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, f.getMemberId());
                    ps.setString(2, alias);
                    ps.setString(3, placeName);
                    ps.setDouble(4, f.getLat());
                    ps.setDouble(5, f.getLng());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("즐겨찾기 번호를 받아오지 못했습니다.");
                        }
                        favoriteId = keys.getLong(1);
                    }
                }

                con.commit();
                // 저장된 값을 객체에도 반영 → 화면에서 바로 f.getFavoriteId() 사용 가능
                f.setFavoriteId(favoriteId);
                f.setAlias(alias);
                f.setPlaceName(placeName);
                return favoriteId;

            } catch (SQLIntegrityConstraintViolationException e) {
                // 3) 을 통과했는데도 UNIQUE(uk_fav_member_alias)에 걸린 경우 (아주 드문 동시 입력)
                con.rollback();
                throw new IllegalStateException("'" + alias + "' 별칭이 이미 있습니다. 다른 이름을 써 주세요.", e);
            } catch (SQLException | RuntimeException e) {
                // RuntimeException(IllegalStateException 등)도 롤백해야 잠금이 바로 풀린다.
                con.rollback();
                throw e;
            }
        }
    }

    /** 한 회원의 즐겨찾기 목록 (먼저 저장한 순서). 호출 화면의 즐겨찾기 목록용. */
    public List<FavoritePlace> findByMemberId(long memberId) throws SQLException {
        String sql = "SELECT * FROM favorite_place WHERE member_id = ? ORDER BY created_at, favorite_id";
        List<FavoritePlace> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    /** 저장된 개수. 화면에서 "3 / 5" 처럼 보여 주거나, 5개면 추가 버튼을 비활성화할 때 쓴다. */
    public int countByMemberId(long memberId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM favorite_place WHERE member_id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * 즐겨찾기 삭제. WHERE 에 member_id 도 넣어서 "내 것"만 지워지게 한다.
     * (favorite_id 만 받으면 다른 사람 번호를 넣어 남의 즐겨찾기를 지울 수 있다)
     *
     * @return 삭제에 성공하면 true, 없거나 내 것이 아니면 false
     */
    public boolean delete(long favoriteId, long memberId) throws SQLException {
        String sql = "DELETE FROM favorite_place WHERE favorite_id = ? AND member_id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, favoriteId);
            ps.setLong(2, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    // ------------------------------------------------------------------
    // 내부 도우미 메서드
    // ------------------------------------------------------------------

    private void validate(FavoritePlace f) {
        if (f == null) {
            throw new IllegalArgumentException("즐겨찾기 정보가 없습니다.");
        }
        if (f.getMemberId() <= 0) {
            throw new IllegalArgumentException("로그인한 회원 정보가 없습니다.");
        }
        checkText(f.getAlias(), "별칭", MAX_ALIAS_LENGTH);
        checkText(f.getPlaceName(), "장소 이름", MAX_PLACE_NAME_LENGTH);
        // NaN : 지도 API 응답이 이상해서 숫자가 아닌 값이 들어온 경우까지 막는다.
        if (Double.isNaN(f.getLat()) || Double.isNaN(f.getLng())
                || f.getLat() < -90 || f.getLat() > 90 || f.getLng() < -180 || f.getLng() > 180) {
            throw new IllegalArgumentException("장소 좌표가 올바르지 않습니다.");
        }
    }

    private void checkText(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + "을(를) 입력해 주세요.");
        }
        if (value.trim().length() > maxLength) {
            throw new IllegalArgumentException(label + "은(는) " + maxLength + "자 이하로 입력해 주세요.");
        }
    }

    /** ResultSet 의 현재 행 1줄을 FavoritePlace 객체로 바꾼다. */
    private FavoritePlace mapRow(ResultSet rs) throws SQLException {
        FavoritePlace f = new FavoritePlace();
        f.setFavoriteId(rs.getLong("favorite_id"));
        f.setMemberId(rs.getLong("member_id"));
        f.setAlias(rs.getString("alias"));
        f.setPlaceName(rs.getString("place_name"));
        f.setLat(rs.getDouble("lat"));
        f.setLng(rs.getDouble("lng"));
        f.setCreatedAt(DaoUtil.getDateTime(rs, "created_at"));
        return f;
    }
}
