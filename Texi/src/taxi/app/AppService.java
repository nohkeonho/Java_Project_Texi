package taxi.app;

import java.awt.image.BufferedImage;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import Login_API.auth.AuthException;
import Login_API.auth.AuthService;
import Texi_signup.ConsentCheckResult;
import Texi_signup.ConsentService;
import taxi.algorithm.ScoreBasedMatcher;
import taxi.algorithm.ScoreBasedMatcher.LatLng;
import taxi.algorithm.ScoreBasedMatcher.MatchResult;
import taxi.algorithm.ScoreBasedMatcher.StopType;
import taxi.algorithm.ScoreBasedMatcher.UserRequest;
import taxi.algorithm.ScoreBasedMatcher.Waypoint;
import taxi.dao.FavoritePlaceDAO;
import taxi.dao.MemberDAO;
import taxi.map.KakaoMapClient;
import taxi.map.MapService;
import taxi.dao.RatingDAO;
import taxi.dao.RideMatchDAO;
import taxi.dao.RideRequestDAO;
import taxi.db.DBConnection;
import taxi.model.FavoritePlace;
import taxi.model.MatchMember;
import taxi.model.Member;
import taxi.model.PenaltyResult;
import taxi.model.RatingSummary;
import taxi.model.Report;
import taxi.model.RideMatch;
import taxi.model.RideRequest;
import taxi.service.RatingService;
import taxi.service.ReportPenaltyService;
import taxi.service.ReportService;

/**
 * 화면(GUI)과 나머지(서버 B, 알고리즘)를 이어 주는 "창구" 클래스. (계획서의 서버 A 역할)
 *
 *   GUI 화면  ──메서드 호출──▶  AppService  ──▶  알고리즘 (ScoreBasedMatcher)
 *                                         └──▶  서버 B (DAO·Service) ──▶ MySQL
 *
 * [화면에서 쓰는 법]
 *   AppService app = AppService.getInstance();      // 프로그램 전체에서 하나만 쓴다
 *   try {
 *       app.login(id, pw);
 *   } catch (AppException e) {
 *       JOptionPane.showMessageDialog(this, e.getMessage());   // 오류 문구를 그대로 보여 주면 된다
 *   }
 *
 * [실행 모드 두 가지]  (4주차: 3계층 구조로 바꾸면서 추가)
 *   - 서버 모드 : Texi 폴더에 client.properties 가 있고 server.url 이 적혀 있으면
 *                 getInstance() 가 RemoteAppService 를 돌려준다. → 앱은 DB 에 접속하지 않고 TaxiServer 에 부탁한다.
 *                 서버(TaxiServer) 안에서는 로그인한 사람마다 이 클래스(AppService)가 하나씩 돌아간다.
 *   - 직접 모드 : client.properties 가 없으면 예전처럼 앱이 MySQL 에 바로 접속한다. (서버 문제 시 비상용)
 *
 * [주의] DB 를 쓰는 메서드는 시간이 걸릴 수 있다. 화면이 멈추지 않도록 SwingWorker 안에서 부르는 것을 권장한다.
 */
public class AppService {

    /** 출발 가능 시간 범위: 지금부터 몇 분 뒤까지 출발할 수 있는지 */
    public static final int DEPART_WINDOW_MINUTES = 30;

    /**
     * 반경 확대 간격(분): 내 호출이 이 시간만큼 기다릴 때마다 픽업 반경을 한 단계 넓힌다. (최대 2단계)
     * 서버 A 담당 코드의 WIDEN_STEP_MINUTES(3분)와 같은 값을 쓴다.
     *   0~3분 : 1.5km,  3~6분 : 2.2km,  6분 이상 : 2.9km   (ScoreBasedMatcher.pickupRadiusKm)
     */
    public static final int EXPANSION_STEP_MINUTES = 3;

    /** 우회 허용 비율: 혼자 갈 때보다 최대 몇 배까지 돌아가도 되는지 (알고리즘 기본값과 같음) */
    private static final double MAX_DETOUR_RATIO = 1.3;

    // ---- 싱글톤: 프로그램 전체에서 AppService(=로그인 상태)는 하나만 있어야 한다 ----
    /**
     * 처음 getInstance() 를 부를 때 만든다 (Holder 방식의 지연 생성).
     * 서버(TaxiServer, Spring)는 getInstance() 를 쓰지 않으므로, 서버에서는 앱용 client.properties 를 읽지 않는다.
     * (클래스 안의 클래스는 처음 쓰일 때 초기화된다는 자바 규칙을 이용한 것. 스레드에도 안전하다)
     */
    private static final class Holder {
        static final AppService INSTANCE = createForThisPc();
    }

    public static AppService getInstance() {
        return Holder.INSTANCE;
    }

    /** 앱 설정 파일. Texi 폴더(프로그램을 실행하는 폴더)에 둔다. */
    public static final String CLIENT_CONFIG_FILE = "client.properties";

    /**
     * client.properties 의 server.url 을 보고 실행 모드를 고른다.
     *   있으면 서버 모드(RemoteAppService), 없거나 비어 있으면 직접 모드(이 클래스).
     */
    private static AppService createForThisPc() {
        String url = null;
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(CLIENT_CONFIG_FILE)) {
            p.load(in);
            url = p.getProperty("server.url");
        } catch (IOException e) {
            // 파일이 없으면 직접 모드
        }
        if (url != null && !url.isBlank()) {
            System.out.println("[실행 모드] 서버 모드: " + url.trim());
            return new RemoteAppService(url.trim());
        }
        System.out.println("[실행 모드] 직접 모드 (client.properties 없음 → 앱이 MySQL 에 바로 접속)");
        return new AppService();
    }

    /**
     * "내 매칭이 바뀌었어요" 신호를 받을 리스너 등록. (서버 A 의 STOMP 푸시)
     * 직접 모드에는 푸시가 없어서 아무것도 하지 않는다 → 화면은 3초 폴링으로만 동작한다.
     * 서버 모드(RemoteAppService)는 신호가 오면 등록한 리스너를 부른다. (화면 스레드가 아닌 스레드에서 불린다)
     */
    public void addMatchChangeListener(Runnable listener) {
        // 직접 모드: 할 일 없음
    }

    /** 푸시를 받을 수 있게 연결돼 있는지 (직접 모드는 항상 false) */
    public boolean isPushConnected() {
        return false;
    }

    /** 서버 모드(RemoteAppService)면 true. 화면이 시작 확인 문구를 고를 때 쓴다. */
    public boolean isRemote() {
        return false;
    }

    /**
     * 앱을 켤 때 "일할 준비가 됐는지" 확인. 문제가 없으면 null, 있으면 사용자에게 보여 줄 문구.
     *   직접 모드: MySQL 에 연결되는지 / 서버 모드(RemoteAppService): 서버가 켜져 있는지
     * db.properties 가 없을 때 나는 ExceptionInInitializerError 는 그대로 던진다 (화면이 따로 안내).
     */
    public String checkBackend() {
        try (Connection con = DBConnection.getConnection()) {
            return con.isValid(2) ? null : "MySQL 연결이 바로 끊어졌습니다. MySQL 서버 상태를 확인해 주세요.";
        } catch (SQLException e) {
            System.err.println("[시작 확인] DB 연결 실패: " + e.getMessage());
            return "MySQL 에 연결하지 못했습니다.\n"
                    + "· MySQL 서버가 켜져 있는지\n"
                    + "· db.properties 의 주소·아이디·비밀번호가 맞는지 확인해 주세요.\n\n"
                    + "(DB 를 고친 뒤 다시 로그인하면 됩니다)";
        }
    }

    // ---- 사용하는 부품들 ----
    private final AuthService authService = new AuthService();
    private final MemberDAO memberDAO = new MemberDAO();
    private final RideRequestDAO requestDAO = new RideRequestDAO();
    private final RideMatchDAO matchDAO = new RideMatchDAO();
    private final FavoritePlaceDAO favoriteDAO = new FavoritePlaceDAO();
    private final RatingDAO ratingDAO = new RatingDAO();
    private final RatingService ratingService = new RatingService();
    private final ReportService reportService = new ReportService();
    private final ReportPenaltyService penaltyService = new ReportPenaltyService();
    private final ScoreBasedMatcher matcher = new ScoreBasedMatcher();

    /** 지도 API 창구. 테스트에서 가짜 서버로 바꿔 끼울 수 있도록 필드에 두지 않고 쓸 때마다 꺼낸다. */
    private static MapService map() {
        return MapService.getInstance();
    }

    private final Session session = new Session();

    /** 테스트에서 새 객체를 만들 수 있도록 열어 둠. 화면에서는 getInstance() 를 쓸 것. */
    AppService() {
    }

    /**
     * 서버(TaxiServer)용: 로그인한 사람마다 AppService 를 하나씩 만든다.
     * AppService 안의 Session 이 "누가 로그인했고 어떤 호출·매칭이 진행 중인지" 를 들고 있으므로,
     * 서버에서는 사람마다 따로 있어야 서로 섞이지 않는다.
     */
    public static AppService newServerSession() {
        return new AppService();
    }

    public Session getSession() {
        return session;
    }

    // =================================================================
    // 1. 회원 (로그인 / 회원가입 / 로그아웃)
    // =================================================================

    /** 로그인. 성공하면 Session 에 회원이 저장된다. 정지·탈퇴 회원은 AppException. */
    public Member login(String email, String password) throws AppException {
        try {
            Member m = authService.login(email, password);
            session.clear();          // 이전 사람의 진행 중 합승 정보가 남지 않게
            session.setMember(m);
            return m;
        } catch (AuthException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /**
     * 로그인 직후 보여 줄 안내 문구. (예: "동승자 2명에게 신고를 받았습니다. ...")
     * 보여 줄 게 없으면 null.
     */
    public String getLoginNotice() throws AppException {
        requireLogin();
        try {
            PenaltyResult p = penaltyService.preview(session.getMemberId());
            return (p == null) ? null : p.getMessage();
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 회원가입. 개인정보·위치정보 동의를 먼저 검사하고, 가입 후 동의 시각을 저장한다.
     *
     * @param gender "M" 또는 "F" (화면의 "남성"/"여성" 을 바꿔서 넘길 것)
     * @return 새 회원 번호
     */
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       boolean privacyAgreed, boolean locationAgreed) throws AppException {
        return signUp(email, password, passwordConfirm, nickname, gender, null, privacyAgreed, locationAgreed);
    }

    /** 동승 스타일까지 함께 저장하는 회원가입. rideStyle 은 비워도 된다. 신분은 "일반" 으로 가입된다. */
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       String rideStyle, boolean privacyAgreed, boolean locationAgreed) throws AppException {
        return signUp(email, password, passwordConfirm, nickname, gender, rideStyle, Member.Identity.GENERAL,
                privacyAgreed, locationAgreed);
    }

    /**
     * 신분(학생/일반)까지 받는 회원가입. 회원가입 화면은 이 메서드를 쓴다.
     *
     * @param identity 학생(STUDENT) / 일반(GENERAL). 매칭에서 상대의 "동승자 유형" 조건과 비교된다.
     */
    public long signUp(String email, String password, String passwordConfirm, String nickname, String gender,
                       String rideStyle, Member.Identity identity, boolean privacyAgreed, boolean locationAgreed)
            throws AppException {
        // 1) 필수 동의 확인 (계획서: 미동의 시 가입 차단)
        ConsentCheckResult consent = ConsentCheckResult.check(privacyAgreed, locationAgreed);
        if (!consent.isOk()) {
            throw new AppException(consent.getMessage());
        }
        try {
            // 가입 전에 스타일 길이부터 검사 → 가입은 됐는데 스타일만 실패하는 상황을 막는다
            String style = AuthService.normalizeRideStyle(rideStyle);
            // 2) 회원가입 (입력 검사·중복 검사·비밀번호 해시는 AuthService 가 한다)
            long memberId = authService.signUp(email, password, passwordConfirm, nickname, gender, identity);
            // 3) 동의 시각 저장
            ConsentService.afterSignup(memberId, privacyAgreed, locationAgreed);
            // 4) 동승 스타일 저장 (입력했을 때만)
            if (style != null) {
                memberDAO.updateRideStyle(memberId, style);
            }
            return memberId;
        } catch (AuthException e) {
            throw new AppException(e.getMessage(), e);
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 로그아웃. 아직 대기 중인 호출이 있으면 취소한다.
     * (그대로 두면 로그아웃한 사람이 다른 사람과 매칭되어 상대방이 하염없이 기다리게 된다)
     */
    public void logout() {
        Long requestId = session.getRequestId();
        if (requestId != null && session.getMatchId() == null) {
            try {
                requestDAO.cancel(requestId);   // 이미 매칭·만료된 요청이면 아무 일도 안 일어난다
            } catch (SQLException e) {
                // 로그아웃은 막지 않는다. 남은 요청은 만료 타이머가 정리한다.
                System.err.println("[로그아웃] 대기 중인 호출 취소 실패: " + e.getMessage());
            }
        }
        session.clear();
    }

    // =================================================================
    // 1-1. 즐겨찾기 장소 (4주차 피드백 : 회원당 최대 5개)
    // =================================================================

    /** 내 즐겨찾기 목록 (먼저 저장한 순서). 호출 화면의 즐겨찾기 목록용. */
    public List<FavoritePlace> getFavorites() throws AppException {
        requireLogin();
        try {
            return favoriteDAO.findByMemberId(session.getMemberId());
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 즐겨찾기 추가. 장소 이름으로 좌표를 찾아서(호출할 때와 같은 방법) 저장한다.
     * 이미 5개거나 같은 별칭이 있으면 AppException (문구를 그대로 화면에 보여 주면 된다).
     *
     * @param alias     별칭 (예: "집")
     * @param placeName 장소 이름 (예: "선문대학교") - 호출 화면에 입력하는 이름과 같다
     */
    public FavoritePlace addFavorite(String alias, String placeName) throws AppException {
        requireLogin();
        PlaceDirectory.Place place = findPlace(placeName == null ? "" : placeName.trim(), "장소");
        FavoritePlace f = new FavoritePlace(session.getMemberId(), alias, place.getName(),
                place.getLat(), place.getLng());
        try {
            favoriteDAO.insert(f);
            return f;
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /** 즐겨찾기 삭제 (내 것만 지워진다). */
    public void deleteFavorite(long favoriteId) throws AppException {
        requireLogin();
        try {
            if (!favoriteDAO.delete(favoriteId, session.getMemberId())) {
                throw new AppException("이미 삭제되었거나 없는 즐겨찾기입니다.");
            }
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    // =================================================================
    // 2. 합승 호출 → 매칭
    // =================================================================

    /**
     * 합승 호출. 지금부터 DEPART_WINDOW_MINUTES 분 안에 출발하는 요청을 저장한다.
     *
     * @param originName 출발지 이름 (예: "선문대학교") - PlaceDirectory 에 등록된 이름·별명
     * @param destName   도착지 이름 (예: "천안터미널")
     * @param passengers 본인 포함 인원 (1~3)
     * @return 저장된 요청 번호
     */
    public long requestRide(String originName, String destName, int passengers) throws AppException {
        // 동승인원·동승자 유형을 고르지 않으면 "정원까지, 상관없음" (4주차 기능 추가 전과 똑같이 동작)
        return requestRide(originName, destName, passengers, RideRequest.TAXI_SEATS, RideRequest.PartnerType.ANY);
    }

    /** 동승인원·동승자 유형만 지정하는 합승 호출. 탑승 선호는 "상관없어요" */
    public long requestRide(String originName, String destName, int passengers,
                            int desiredRiders, RideRequest.PartnerType partnerType) throws AppException {
        return requestRide(originName, destName, passengers, desiredRiders, partnerType, RideRequest.RidePref.ANY);
    }

    /**
     * 동승인원·동승자 유형·탑승 선호까지 지정하는 합승 호출. (4주차 피드백) 호출 화면은 이 메서드를 쓴다.
     *
     * @param passengers    내 일행 수 (본인 포함, 1~3)
     * @param desiredRiders 동승인원 = 나 포함 택시 전체 희망 인원 (2~4, 일행 수보다 커야 함)
     * @param partnerType   동승자 유형 (상관없음/학생/일반) = 매칭 조건. 상대의 신분이 이 조건에 맞아야 매칭된다
     * @param ridePref      탑승 선호 (상관없어요/조용히/대화) = 매칭 결과 화면에서 동승자에게 보여 주기만 한다
     */
    public long requestRide(String originName, String destName, int passengers, int desiredRiders,
                            RideRequest.PartnerType partnerType, RideRequest.RidePref ridePref) throws AppException {
        requireLogin();
        PlaceDirectory.Place origin = findPlace(originName, "출발지");
        PlaceDirectory.Place dest = findPlace(destName, "도착지");

        // 혼자 갈 때의 예상 거리·요금: 지도 API 의 실제 도로 거리 (실패하면 직선거리 x 1.25)
        double soloKm = roadDistanceKm(toLatLng(origin), List.of(), toLatLng(dest));

        LocalDateTime now = LocalDateTime.now().withNano(0);
        RideRequest r = new RideRequest();
        r.setMemberId(session.getMemberId());
        r.setOriginName(origin.getName());
        r.setOriginLat(origin.getLat());
        r.setOriginLng(origin.getLng());
        r.setDestName(dest.getName());
        r.setDestLat(dest.getLat());
        r.setDestLng(dest.getLng());
        r.setPassengerCount(passengers);
        r.setDesiredRiders(desiredRiders);
        r.setPartnerType(partnerType);
        r.setRidePref(ridePref);
        r.setDepartFrom(now);
        r.setDepartUntil(now.plusMinutes(DEPART_WINDOW_MINUTES));
        r.setEstDistanceM((int) Math.round(soloKm * 1000));
        r.setEstFare(matcher.estimateTaxiFare(soloKm));

        try {
            long requestId = requestDAO.insert(r);   // 정지 회원·위치 미동의·중복 요청은 여기서 막힌다
            session.setRequestId(requestId);
            session.setMatchId(null);
            return requestId;
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /**
     * 혼자 탈 때의 예상 택시 요금 (호출 화면에 미리 보여 주는 용도, DB 를 쓰지 않음).
     * 계산식은 알고리즘(ScoreBasedMatcher)과 같다: 직선거리 × 1.25(도로 보정) → 기본요금 4,800원 + 거리 요금
     */
    public int estimateSoloFare(String originName, String destName) throws AppException {
        PlaceDirectory.Place origin = findPlace(originName, "출발지");
        PlaceDirectory.Place dest = findPlace(destName, "도착지");
        double km = roadDistanceKm(toLatLng(origin), List.of(), toLatLng(dest));
        return matcher.estimateTaxiFare(km);
    }

    /**
     * 호출 취소 (아직 매칭되지 않은 대기 중 요청만).
     * 매칭 화면에서 "매칭 취소하기" 를 눌렀을 때 쓴다.
     */
    public void cancelRequest() throws AppException {
        long requestId = requireRequest();
        try {
            if (!requestDAO.cancel(requestId)) {
                throw new AppException("이미 매칭되었거나 끝난 요청은 취소할 수 없습니다.");
            }
            session.clearRide();
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 매칭 후보 미리보기 (점수 높은 순).
     * "평점이 매칭 점수에 반영되는지" 를 보여 주는 용도. 실제 매칭은 findMatch() 가 한다.
     */
    public List<CandidateView> previewCandidates() throws AppException {
        long myRequestId = requireRequest();
        try {
            RideRequest me = requestDAO.findById(myRequestId);
            List<RideRequest> candidates = requestDAO.findCandidates(myRequestId);
            Map<Long, RatingSummary> ratings = loadRatings(me, candidates);

            List<CandidateView> list = new ArrayList<>();
            for (RideRequest c : candidates) {
                // 나와 이 후보 둘만 묶었을 때 알고리즘 점수
                List<UserRequest> pair = new ArrayList<>();
                pair.add(toUserRequest(me, ratings, anchorTime(c)));   // 나를 기준(anchor)으로
                pair.add(toUserRequest(c, ratings, null));
                Double score = null;
                // 매칭 찾기(findMatch)와 같은 반경 단계로 계산해야 미리보기 점수와 실제 매칭이 어긋나지 않는다
                for (MatchResult res : matcher.match(pair, System.currentTimeMillis(), expansionStep(me))) {
                    if (res.users.size() == 2) {
                        score = res.totalScore;
                    }
                }
                RatingSummary s = ratings.get(c.getMemberId());
                Member m = memberDAO.findById(c.getMemberId());
                list.add(new CandidateView(c.getMemberId(), m.getNickname(), s.getAvgRating(),
                        s.getRatingCount(), s.getRatingScore(), score));
            }
            // 매칭 점수 높은 순 (묶을 수 없는 후보는 맨 뒤)
            list.sort(Comparator.comparing(CandidateView::getMatchScore,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            return list;
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 매칭 실행. 알고리즘으로 같이 탈 사람을 고르고 DB 에 저장한다.
     *
     *  1) 서버 B : 같은 성별·같은 시간대·자리 여유가 있는 후보 검색 (findCandidates)
     *  2) 서버 B : 후보들의 평점 요약 조회 (평점 개수까지 반영한 보정 평점)
     *  3) 알고리즘 : 점수 기반 매칭 (경로 겹침 40 + 우회 30 + 대기시간 20 + 평점 10)
     *  4) 서버 B : 매칭 저장 (createMatch - 성별·인원·시간·분담금 합계를 한 번 더 검사)
     *  5) 가상 회원(시뮬레이터·시드 데이터)은 사람이 누를 수 없으니 자동으로 수락 처리
     *
     * @return 매칭 결과. 같이 탈 사람이 없으면 null (화면에서 "매칭 실패/대기 중" 표시)
     */
    public MatchView findMatch() throws AppException {
        long myRequestId = requireRequest();
        if (session.getMatchId() != null) {
            MatchView current = getCurrentMatch();
            if (current != null && current.getStatus() != RideMatch.Status.CANCELLED) {
                return current;   // 이미 매칭됐으면 그 결과를 그대로 보여 준다
            }
            // 다른 동승자가 거절해서 매칭이 취소됨 → 내 요청은 다시 WAITING 이므로 이어서 새로 찾는다
            session.setMatchId(null);
        }
        try {
            RideRequest me = requestDAO.findById(myRequestId);
            MatchView already = checkMyRequestState(me);
            if (already != null) {
                return already;
            }
            List<RideRequest> candidates = requestDAO.findCandidates(myRequestId);
            if (candidates.isEmpty()) {
                return null;
            }
            Map<Long, RatingSummary> ratings = loadRatings(me, candidates);

            // 알고리즘 입력 만들기
            // 알고리즘은 "가장 오래 기다린 요청" 을 기준(anchor)으로 그룹을 만든다.
            // 내 요청을 기준으로 묶어야 하므로, 내 요청 시각을 가장 이른 시각으로 넣는다.
            List<UserRequest> queue = new ArrayList<>();
            Map<String, RideRequest> requestOfUser = new HashMap<>();
            queue.add(toUserRequest(me, ratings, anchorTime(candidates.toArray(new RideRequest[0]))));
            requestOfUser.put(userId(me), me);
            for (RideRequest c : candidates) {
                queue.add(toUserRequest(c, ratings, null));
                requestOfUser.put(userId(c), c);
            }

            // 내가 들어 있는 그룹 찾기
            MatchResult mine = null;
            // 오래 기다린 만큼 반경을 넓혀서 찾는다 (넓힌 단계만큼 매칭 점수는 감점)
            for (MatchResult res : matcher.match(queue, System.currentTimeMillis(), expansionStep(me))) {
                for (UserRequest u : res.users) {
                    if (u.userId.equals(userId(me))) {
                        mine = res;
                    }
                }
            }
            if (mine == null) {
                return null;   // 경로·우회 조건이 맞는 사람이 없음
            }

            // 알고리즘 결과(km 단위) → 서버 B 형식(m 단위)으로 바꿔서 저장
            long matchId = saveMatch(mine, requestOfUser);
            autoAcceptVirtualMembers(matchId);
            session.setMatchId(matchId);
            return getCurrentMatch();
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            // 예) 그 사이에 상대가 다른 사람과 매칭됨 → 다시 시도하면 된다
            throw new AppException("매칭 중 문제가 생겼습니다: " + e.getMessage(), e);
        }
    }

    /** 지금 진행 중인 매칭을 다시 읽어 온다. (상태가 바뀌었는지 확인할 때) 매칭이 없으면 null. */
    public MatchView getCurrentMatch() throws AppException {
        requireLogin();
        if (session.getMatchId() == null) {
            return null;
        }
        try {
            return loadMatchView(session.getMatchId());
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /** 매칭 제안 수락. 모두 수락하면 "탑승중" 이 된다. */
    public MatchView acceptMatch() throws AppException {
        return respond(MatchMember.Response.ACCEPTED);
    }

    /** 매칭 제안 거절. 매칭이 취소되고, 내 요청도 취소된다. (다시 호출하면 됨) */
    public void rejectMatch() throws AppException {
        respond(MatchMember.Response.REJECTED);
        session.clearRide();
    }

    /**
     * 내리기(탑승 완료). 완료되어야 결제 완료 화면·평점·신고로 넘어갈 수 있다.
     * 동승자들은 각자 [하차 완료]를 누른다. 먼저 누른 사람이 매칭을 COMPLETED 로 바꾸므로,
     * 나중에 누른 사람은 UPDATE 할 것이 없다(false). 이때 이미 COMPLETED 라면 실패가 아니라
     * "벌써 완료됨"이므로 그대로 성공 처리한다. (같은 요청을 여러 번 해도 결과가 같게 = 멱등성)
     */
    public MatchView completeRide() throws AppException {
        Long matchId = requireMatch();
        try {
            if (!matchDAO.complete(matchId)) {
                MatchView current = loadMatchView(matchId);
                if (current.getStatus() == RideMatch.Status.COMPLETED) {
                    return current;   // 다른 동승자가 먼저 하차 처리함 → 나도 결제 화면으로
                }
                throw new AppException("탑승 중인 합승만 완료할 수 있습니다. (모두 수락했는지 확인해 주세요)");
            }
            return loadMatchView(matchId);
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 결제 완료 화면용 영수증. 하차(완료)된 합승에서만 만들 수 있다.
     * "혼자 탔다면" 요금은 내 출발지 → 목적지를 알고리즘 요금 공식으로 다시 계산한 값이다.
     */
    public RideReceipt getRideReceipt() throws AppException {
        Long matchId = requireMatch();
        try {
            MatchView match = loadMatchView(matchId);
            if (match.getStatus() != RideMatch.Status.COMPLETED) {
                throw new AppException("아직 하차가 끝나지 않은 합승입니다.");
            }
            MatchView.Rider me = null;
            for (MatchView.Rider r : match.getRiders()) {
                if (r.isMe()) {
                    me = r;
                    break;
                }
            }
            if (me == null) {
                throw new AppException("이 합승의 탑승자가 아닙니다.");
            }
            int soloFare = estimateSoloFare(me.getOriginName(), match.getDestinationName());
            return new RideReceipt(me.getOriginName(), match.getDestinationName(), me.getFareShare(),
                    match.getTotalFare(), soloFare, match.getTotalPassengers(), match.getTotalDistanceM(),
                    match.getPartners());
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    // =================================================================
    // 3. 평점 · 신고 (완료된 합승에서만)
    // =================================================================

    /**
     * 동승자에게 평점 주기.
     * @param score 1~5. 고르지 않았으면 null 을 넘기면 저장하지 않고 false.
     */
    public boolean rate(long partnerId, Integer score) throws AppException {
        Long matchId = requireMatch();
        try {
            return ratingService.submit(matchId, session.getMemberId(), partnerId, score);
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /**
     * 동승자 신고. 내용이 비어 있으면 저장하지 않고 false.
     * 저장되면 신고 누적 검사도 자동으로 된다. (서로 다른 3명 → 상대방 이용정지)
     */
    public boolean report(long partnerId, String detail) throws AppException {
        return report(partnerId, Report.Reason.OTHER, detail);
    }

    /** 신고 사유(노쇼, 불쾌한 언행 등)를 골라서 신고. */
    public boolean report(long partnerId, Report.Reason reason, String detail) throws AppException {
        Long matchId = requireMatch();
        try {
            return reportService.submit(matchId, session.getMemberId(), partnerId, reason, detail);
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /** 평점·신고까지 끝나면 호출. 다음 호출을 할 수 있게 진행 중 정보를 비운다. */
    public void finishRide() {
        session.clearRide();
    }

    // =================================================================
    // 4. 기타 (프로필 화면, 주기적 작업)
    // =================================================================

    /** 내 평점 요약 (프로필 화면용). */
    /**
     * 프로필 화면용: DB 에서 내 정보를 다시 읽는다. (로그인 때 받은 정보는 그 뒤 수정 내용이 반영 안 됨)
     * 비밀번호 해시는 화면에 필요 없으므로 지워서 돌려준다.
     */
    public Member getMyProfile() throws AppException {
        requireLogin();
        try {
            Member m = memberDAO.findById(session.getMemberId());
            if (m == null) {
                throw new AppException("회원 정보를 찾을 수 없습니다.");
            }
            m.setPasswordHash(null);
            return m;
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /** 닉네임·동승 스타일 수정. 성공하면 새 정보를 돌려주고 세션의 회원 정보도 바꾼다. */
    public Member updateProfile(String nickname, String rideStyle) throws AppException {
        requireLogin();
        try {
            authService.updateProfile(session.getMemberId(), nickname, rideStyle);
        } catch (AuthException e) {
            throw new AppException(e.getMessage(), e);
        }
        Member updated = getMyProfile();
        session.setMember(updated);   // 인사말·매칭 화면이 바뀐 닉네임을 쓰도록
        return updated;
    }

    /** 비밀번호 변경 (현재 비밀번호 확인 필요). */
    public void changePassword(String currentPassword, String newPassword, String newPasswordConfirm)
            throws AppException {
        requireLogin();
        try {
            authService.changePassword(session.getMemberId(), currentPassword, newPassword, newPasswordConfirm);
        } catch (AuthException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    public RatingSummary getMyRating() throws AppException {
        requireLogin();
        try {
            return ratingDAO.findSummary(session.getMemberId());
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /**
     * 매칭을 찾기 전에 내 요청 상태를 확인한다.
     *  - WAITING   : 그대로 매칭을 찾는다 (null 반환)
     *  - MATCHED   : 다른 사람이 먼저 매칭을 찾으면서 나를 넣은 경우 → 그 매칭을 돌려준다
     *  - EXPIRED   : 출발 가능 시간(30분)이 지나 만료됨 → 다시 호출하라고 안내
     *  - CANCELLED : 취소됨 → 다시 호출하라고 안내
     */
    private MatchView checkMyRequestState(RideRequest me) throws SQLException, AppException {
        switch (me.getStatus()) {
            case WAITING:
                return null;
            case MATCHED: {
                RideMatch match = matchDAO.findLatestByRequestId(me.getRequestId());
                if (match == null) {
                    return null;
                }
                session.setMatchId(match.getMatchId());
                return loadMatchView(match.getMatchId());
            }
            case EXPIRED:
                session.clearRide();
                throw new AppException("호출한 지 " + DEPART_WINDOW_MINUTES
                        + "분이 지나 요청이 만료되었습니다. 다시 호출해 주세요.");
            default:
                session.clearRide();
                throw new AppException("취소된 호출입니다. 다시 호출해 주세요.");
        }
    }

    /**
     * 이 매칭에 함께 탄 회원 번호들 (서버가 "매칭이 바뀌었어요" 알림을 보낼 대상을 고를 때 쓴다).
     * 로그인과 상관없는 조회라 서버의 systemApp 이 부른다.
     */
    public List<Long> memberIdsOfMatch(long matchId) throws AppException {
        try {
            List<Long> ids = new ArrayList<>();
            for (MatchMember mm : matchDAO.findMembersByMatchId(matchId)) {
                ids.add(mm.getMemberId());
            }
            return ids;
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    /** 출발 시간이 지난 대기 요청을 만료 처리. 1분마다 javax.swing.Timer 로 부르면 된다. */
    public int expireOldRequests() throws AppException {
        try {
            return requestDAO.expireOldRequests();
        } catch (SQLException e) {
            throw AppException.db(e);
        }
    }

    // =================================================================
    // 내부 도우미 메서드
    // =================================================================

    private void requireLogin() throws AppException {
        if (!session.isLoggedIn()) {
            throw new AppException("로그인이 필요합니다.");
        }
    }

    private long requireRequest() throws AppException {
        requireLogin();
        if (session.getRequestId() == null) {
            throw new AppException("먼저 합승을 호출해 주세요.");
        }
        return session.getRequestId();
    }

    private Long requireMatch() throws AppException {
        requireLogin();
        if (session.getMatchId() == null) {
            throw new AppException("진행 중인 합승이 없습니다.");
        }
        return session.getMatchId();
    }

    /**
     * 장소 이름 → 좌표.
     *  1) 시연용으로 등록한 장소(PlaceDirectory)를 먼저 찾는다.
     *     → "선문대학교", "천안터미널" 은 항상 같은 정식 이름이 되어, 알고리즘의 "같은 목적지" 비교가 안정적이다.
     *     → API 사용량도 아낄 수 있다.
     *  2) 없으면 카카오 장소 검색 (키가 있을 때만). 찾은 장소는 카카오의 장소 이름을 그대로 쓴다.
     */
    private PlaceDirectory.Place findPlace(String name, String label) throws AppException {
        PlaceDirectory.Place p = PlaceDirectory.find(name);
        if (p != null) {
            return p;
        }
        KakaoMapClient.FoundPlace found = map().searchPlace(name);
        if (found != null) {
            return new PlaceDirectory.Place(found.name, found.lat, found.lng);
        }
        if (map().isApiEnabled()) {
            throw new AppException(label + " '" + name + "' 을(를) 찾을 수 없습니다. 장소 이름을 다시 확인해 주세요.");
        }
        throw new AppException(label + " '" + name + "' 을(를) 찾을 수 없습니다. 목록에 있는 장소를 입력해 주세요.");
    }

    /**
     * 실제 도로 거리(km). 출발 → 경유지들 → 도착 순서.
     * 지도 API 가 없거나 실패하면, 알고리즘과 같은 방식(구간별 직선거리 x 1.25)으로 계산한다.
     */
    private double roadDistanceKm(LatLng origin, List<LatLng> waypoints, LatLng dest) {
        KakaoMapClient.DriveResult road = map().drive(origin, waypoints, dest);
        if (road != null) {
            return road.distanceM / 1000.0;
        }
        double km = 0;
        LatLng prev = origin;
        for (LatLng w : waypoints) {
            km += matcher.calculateDistanceKm(prev, w);
            prev = w;
        }
        return km + matcher.calculateDistanceKm(prev, dest);
    }

    /** 지도 API 상태 (화면·로그 표시용). 예) "지도 API 사용 (키 32자리)" */
    public String getMapStatus() {
        return map().getStatusText();
    }

    /**
     * 호출 화면용 지도: 출발지·도착지 마커 + 실제 도로 경로 선.
     * 길찾기 결과는 예상 요금을 계산할 때 이미 받아 둔 것(캐시)을 다시 쓴다 → API 를 더 부르지 않는다.
     * 장소를 모르거나 API 를 못 쓰면 null (화면은 그림 지도를 그린다).
     */
    public BufferedImage loadRouteMap(String originName, String destName, int width, int height) {
        try {
            LatLng origin = toLatLng(findPlace(originName, "출발지"));
            LatLng dest = toLatLng(findPlace(destName, "도착지"));
            KakaoMapClient.DriveResult drive = map().drive(origin, List.of(), dest);
            return map().routeMap(List.of(origin, dest), drive == null ? List.of() : drive.path, width, height);
        } catch (AppException e) {
            return null;
        }
    }

    /**
     * 매칭 화면용 지도: 탑승 순서대로 타는 곳 + 목적지 마커, 그리고 그 순서대로 도는 경로 선.
     * (정적 지도는 마커 최대 5개 = 4명 + 목적지)
     */
    public BufferedImage loadMatchMap(MatchView match, int width, int height) {
        List<LatLng> stops = new ArrayList<>();   // 탑승 순서대로, 같은 곳은 한 번만
        for (MatchView.Rider r : match.getRiders()) {
            LatLng p = new LatLng(r.getOriginLat(), r.getOriginLng());
            if (stops.isEmpty() || matcher.calculateDistanceKm(stops.get(stops.size() - 1), p) > 0.005) {
                stops.add(p);
            }
        }
        LatLng dest = new LatLng(match.getDestLat(), match.getDestLng());
        List<LatLng> markers = new ArrayList<>(stops);
        markers.add(dest);
        KakaoMapClient.DriveResult drive = stops.isEmpty() ? null
                : map().drive(stops.get(0), stops.subList(1, stops.size()), dest);
        return map().routeMap(markers, drive == null ? List.of() : drive.path, width, height);
    }

    /** 알고리즘은 사용자 ID 를 문자열로 쓰므로 회원 번호를 문자열로 바꿔서 쓴다. */
    private static String userId(RideRequest r) {
        return String.valueOf(r.getMemberId());
    }

    private static LatLng toLatLng(PlaceDirectory.Place p) {
        return new LatLng(p.getLat(), p.getLng());
    }

    /**
     * 내 요청을 그룹의 기준(anchor)으로 만들기 위한 시각: 후보들 중 가장 이른 요청보다 1초 앞.
     * (아주 옛날 시각을 넣으면 알고리즘이 "엄청 오래 기다렸다" 고 보고 대기시간 점수를 부풀리기 때문에 1초만 앞당긴다)
     */
    private static long anchorTime(RideRequest... candidates) {
        long earliest = System.currentTimeMillis();
        for (RideRequest c : candidates) {
            earliest = Math.min(earliest, toMillis(c.getCreatedAt()));
        }
        return earliest - 1000;
    }

    /**
     * 내 호출의 반경 확대 단계 (0~2). 호출한 뒤 EXPANSION_STEP_MINUTES 분마다 1씩 올라간다.
     * 기다리는 화면이 몇 초마다 findMatch() 를 다시 부르므로, 오래 기다릴수록 저절로 넓은 반경으로 찾게 된다.
     */
    public static int expansionStep(RideRequest me) {
        if (me == null || me.getCreatedAt() == null) {
            return 0;
        }
        long waitedMinutes = java.time.Duration.between(me.getCreatedAt(), LocalDateTime.now()).toMinutes();
        return (int) Math.max(0, Math.min(ScoreBasedMatcher.MAX_EXPANSION_STEP, waitedMinutes / EXPANSION_STEP_MINUTES));
    }

    private static long toMillis(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** 나와 후보들의 평점 요약을 SQL 한 번으로 가져온다. */
    private Map<Long, RatingSummary> loadRatings(RideRequest me, List<RideRequest> candidates) throws SQLException {
        List<Long> ids = new ArrayList<>();
        ids.add(me.getMemberId());
        for (RideRequest c : candidates) {
            ids.add(c.getMemberId());
        }
        return ratingDAO.findSummaries(ids);
    }

    /**
     * 서버 B 의 요청(RideRequest) → 알고리즘 입력(UserRequest) 변환.
     *
     * @param requestTimeOverride null 이면 요청을 만든 시각을 쓰고, 값이 있으면 그 시각으로 넣는다.
     *                            (내 요청을 그룹의 기준으로 만들 때 사용)
     */
    private UserRequest toUserRequest(RideRequest r, Map<Long, RatingSummary> ratings, Long requestTimeOverride)
            throws SQLException {
        RatingSummary s = ratings.get(r.getMemberId());
        // 평균 평점 대신 "보정 평점" 을 넘긴다: 평점 1개짜리 5점보다 50개짜리 4.8점을 더 믿기 위해
        double rating = (s == null) ? ScoreBasedMatcher.DEFAULT_NEW_USER_RATING : s.getAdjustedRating();
        long requestTime = (requestTimeOverride != null) ? requestTimeOverride
                : toMillis(r.getCreatedAt());
        return new UserRequest(
                userId(r),
                r.getOriginName(), new LatLng(r.getOriginLat(), r.getOriginLng()),
                r.getDestName(), new LatLng(r.getDestLat(), r.getDestLng()),
                MAX_DETOUR_RATIO,
                r.getPassengerCount(),
                requestTime,
                rating,
                false,    // 정지 회원은 findCandidates 가 이미 빼 줬으므로 항상 false
                r.getDesiredRiders(),    // 동승인원 → 알고리즘이 이 인원을 넘는 그룹을 만들지 않는다
                // 학생/일반 조건: 후보 SQL 은 "나 ↔ 후보" 만 비교하므로, 후보끼리도 맞는지는 알고리즘이 그룹을 만들며 확인한다
                toAlgorithmType(memberDAO.findById(r.getMemberId())),
                ScoreBasedMatcher.PartnerType.valueOf(r.getPartnerType().name()));   // 이름이 같아서 바로 바꿀 수 있다
    }

    /** 회원 신분(DB 모델) → 알고리즘의 신분 enum. 회원을 못 찾으면 기본값(일반) */
    private static ScoreBasedMatcher.MemberType toAlgorithmType(Member m) {
        if (m == null || m.getIdentity() == null) {
            return ScoreBasedMatcher.MemberType.GENERAL;
        }
        return ScoreBasedMatcher.MemberType.valueOf(m.getIdentity().name());
    }

    /**
     * 알고리즘 결과 → DB 저장.
     *  - 거리: km → m (반올림)
     *  - 탑승 순서: 알고리즘의 경유 순서(route)에서 PICKUP 이 나온 순서
     *  - 하차 순서: 목적지가 모두 같아서 한 번에 내리지만, DB 는 서로 다른 번호를 요구하므로 탑승 순서와 같게 넣는다
     *  - 각자 탄 거리: (우회율 × 혼자 갈 때 거리)
     */
    private long saveMatch(MatchResult res, Map<String, RideRequest> requestOfUser) throws SQLException {
        // 최종 경로 한 번만 지도 API 로 실제 도로 거리를 구해서 총 요금·분담금을 다시 계산한다.
        // (후보 조합마다 API 를 부르면 사용량이 금방 바닥나므로, 점수 계산은 알고리즘의 추정 거리 그대로 둔다)
        RoadFare road = roadFareForRoute(res);

        RideMatch match = new RideMatch();
        match.setMatchScore(res.totalScore);
        match.setTotalDistanceM(road.distanceM);
        match.setTotalFare(road.totalFare);

        List<MatchMember> members = new ArrayList<>();
        int order = 1;
        for (Waypoint w : res.route) {
            if (w.type != StopType.PICKUP) {
                continue;
            }
            RideRequest r = requestOfUser.get(w.userId);
            UserRequest u = findUser(res, w.userId);
            double soloKm = matcher.calculateDistanceKm(u.origin, u.destination);
            double rideKm = soloKm * res.personalDetourRatios.getOrDefault(w.userId, 1.0);

            MatchMember mm = new MatchMember();
            mm.setRequestId(r.getRequestId());
            mm.setMemberId(r.getMemberId());
            mm.setPickupOrder(order);
            mm.setDropoffOrder(order);
            mm.setOwnDistanceM((int) Math.round(rideKm * 1000));
            mm.setDetourM((int) Math.max(0, Math.round((rideKm - soloKm) * 1000)));
            mm.setMatchScore(res.totalScore);
            mm.setFareShare(road.fareSplit.get(w.userId));
            members.add(mm);
            order++;
        }
        return matchDAO.createMatch(match, members);
    }

    /** 최종 경로의 거리·총 요금·분담금 묶음 */
    private static final class RoadFare {
        final int distanceM;
        final int totalFare;
        final Map<String, Integer> fareSplit;

        RoadFare(int distanceM, int totalFare, Map<String, Integer> fareSplit) {
            this.distanceM = distanceM;
            this.totalFare = totalFare;
            this.fareSplit = fareSplit;
        }
    }

    /**
     * 알고리즘이 정한 탑승 순서대로 지도 API 에 실제 도로 거리를 묻는다.
     *  - 성공: 실제 거리로 총 요금을 다시 계산하고, 알고리즘의 분담 규칙(혼자 갈 거리 비율)으로 다시 나눈다.
     *  - 실패: 알고리즘의 결과(추정 거리·요금)를 그대로 쓴다.
     */
    private RoadFare roadFareForRoute(MatchResult res) {
        List<LatLng> stops = new ArrayList<>();   // 탑승 순서대로 타는 곳
        for (Waypoint w : res.route) {
            if (w.type != StopType.PICKUP) {
                continue;
            }
            LatLng p = findUser(res, w.userId).origin;
            // 같은 곳에서 여러 명이 타면(예: 모두 선문대 정문) 그 지점은 한 번만 들른다.
            // 같은 좌표를 경유지로 여러 번 보내면 길찾기 API 가 "같은 지점" 오류를 낼 수 있기 때문이다.
            if (stops.isEmpty() || matcher.calculateDistanceKm(stops.get(stops.size() - 1), p) > 0.005) {
                stops.add(p);
            }
        }
        LatLng dest = res.users.get(0).destination;   // 같은 목적지끼리만 매칭되므로 아무나의 목적지
        KakaoMapClient.DriveResult drive = stops.isEmpty() ? null
                : map().drive(stops.get(0), stops.subList(1, stops.size()), dest);
        if (drive == null) {
            return new RoadFare((int) Math.round(res.totalDistanceKm * 1000), res.totalFare, res.fareSplit);
        }
        int totalFare = matcher.estimateTaxiFare(drive.distanceM / 1000.0);
        return new RoadFare(drive.distanceM, totalFare, matcher.calculateProportionalFare(res.users, totalFare));
    }

    private static UserRequest findUser(MatchResult res, String userId) {
        for (UserRequest u : res.users) {
            if (u.userId.equals(userId)) {
                return u;
            }
        }
        throw new IllegalStateException("알고리즘 결과에 사용자 " + userId + " 가 없습니다.");
    }

    /** 가상 회원(is_virtual = 1)은 화면에서 수락 버튼을 누를 사람이 없으므로 자동으로 수락시킨다. (나는 제외) */
    private void autoAcceptVirtualMembers(long matchId) throws SQLException {
        long myId = session.getMemberId();
        for (MatchMember mm : matchDAO.findMembersByMatchId(matchId)) {
            if (mm.getMemberId() == myId) {
                continue;
            }
            Member m = memberDAO.findById(mm.getMemberId());
            if (m != null && m.isVirtual()) {
                matchDAO.respond(mm.getMatchMemberId(), MatchMember.Response.ACCEPTED);
            }
        }
    }

    private MatchView respond(MatchMember.Response response) throws AppException {
        Long matchId = requireMatch();
        try {
            for (MatchMember mm : matchDAO.findMembersByMatchId(matchId)) {
                if (mm.getMemberId() == session.getMemberId()) {
                    matchDAO.respond(mm.getMatchMemberId(), response);
                    return loadMatchView(matchId);
                }
            }
            throw new AppException("이 매칭의 참여자가 아닙니다.");
        } catch (SQLException e) {
            throw AppException.db(e);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new AppException(e.getMessage(), e);
        }
    }

    /** DB 4개 테이블을 모아서 MatchView 하나로 만든다. */
    private MatchView loadMatchView(long matchId) throws SQLException {
        RideMatch match = matchDAO.findById(matchId);
        if (match == null) {
            return null;
        }
        List<MatchView.Rider> riders = new ArrayList<>();
        String destination = "";
        double destLat = 0;
        double destLng = 0;
        for (MatchMember mm : matchDAO.findMembersByMatchId(matchId)) {   // 탑승 순서대로 온다
            Member m = memberDAO.findById(mm.getMemberId());
            RideRequest r = requestDAO.findById(mm.getRequestId());
            destination = r.getDestName();
            destLat = r.getDestLat();
            destLng = r.getDestLng();
            riders.add(new MatchView.Rider(
                    mm.getMemberId(), m.getNickname(), r.getOriginName(), mm.getPickupOrder(), mm.getFareShare(),
                    session.isLoggedIn() && mm.getMemberId() == session.getMemberId(),
                    mm.getResponse() == MatchMember.Response.ACCEPTED,
                    m.getAvgRating(), m.getRatingCount(),
                    r.getOriginLat(), r.getOriginLng(), r.getPassengerCount(), m.getIdentity(), r.getRidePref()));
        }
        return new MatchView(matchId, match.getStatus(), destination,
                match.getTotalFare() == null ? 0 : match.getTotalFare(),
                match.getTotalDistanceM() == null ? 0 : match.getTotalDistanceM(),
                match.getMatchScore(), riders, destLat, destLng);
    }
}
