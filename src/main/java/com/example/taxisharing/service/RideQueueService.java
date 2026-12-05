package com.example.taxisharing.service;

import com.example.taxisharing.algorithm.CarpoolAlgorithm;
import com.example.taxisharing.dto.MatchStatus;
import com.example.taxisharing.dto.MemberInfoDto;
import com.example.taxisharing.dto.PartnerType;
import com.example.taxisharing.dto.RideRequestDto;
import com.example.taxisharing.dto.RideResponseDto;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 메모리 대기열 + 매칭 확정 + 상태 관리.
 * 모든 상태 변경 메서드는 synchronized (단일 인스턴스 기준 동시성 보호).
 * 결과는 사용자별 토픽 /sub/match/{userId} 로 푸시합니다.
 */
@Service
public class RideQueueService {

    /** 대기 최대 시간 */
    private static final long MAX_WAIT_MINUTES = 10;
    /** 출발 시간 허용 오차(분). 알고리즘 담당의 TIME_WINDOW_MINUTES와 값을 맞출 것 */
    private static final long TIME_WINDOW_MINUTES = 15;
    /** 기본 반경(m). 알고리즘 담당의 ORIGIN/DEST_RADIUS_METERS와 값을 맞출 것 */
    private static final double BASE_ORIGIN_RADIUS = 500.0;
    private static final double BASE_DEST_RADIUS = 1000.0;
    /** 대기 N분마다 반경을 기본값의 (1 + 단계)배로 확대, 최대 단계 */
    private static final long WIDEN_STEP_MINUTES = 3;
    private static final int MAX_WIDEN_LEVEL = 2;

    private final AtomicLong requestIdGen = new AtomicLong(1L);
    private final AtomicLong groupIdGen = new AtomicLong(1L);

    private final Map<Long, RideRequestDto> waiting = new LinkedHashMap<>();
    private final Map<String, Long> waitingByUser = new HashMap<>();   // userId -> requestId
    private final Map<Long, RideGroup> groups = new HashMap<>();
    private final Map<String, Long> groupByUser = new HashMap<>();     // userId -> groupId

    private final SimpMessagingTemplate messaging;
    private final MemberProfileProvider profileProvider;

    public RideQueueService(SimpMessagingTemplate messaging, MemberProfileProvider profileProvider) {
        this.messaging = messaging;
        this.profileProvider = profileProvider;
    }

    // ---------- 요청 등록 / 매칭 ----------

    public synchronized void processRideRequest(RideRequestDto request) {
        if (request == null) return;

        String error = request.validationError();
        if (error != null) {
            // STOMP에는 HTTP 상태코드가 없어 errorCode 400으로 대신 알림
            push(request.getUserId(), RideResponseDto.error(400, error, request.getUserId(), null));
            return;
        }

        String userId = request.getUserId();
        if (waitingByUser.containsKey(userId)) {
            push(userId, RideResponseDto.error(409, "이미 대기 중인 요청이 있습니다.", userId,
                    waitingByUser.get(userId)));
            return;
        }
        if (groupByUser.containsKey(userId)) {
            push(userId, RideResponseDto.error(409, "이미 매칭되어 진행 중인 합승이 있습니다.", userId, null));
            return;
        }

        // ID는 서버에서만 발급 (클라이언트 값 무시)
        long reqId = requestIdGen.getAndIncrement();
        request.setRequestId(reqId);
        request.setCreatedAt(LocalDateTime.now());
        if (request.getDepartureTime() == null) {
            request.setDepartureTime(LocalDateTime.now());
        }

        waiting.put(reqId, request);
        waitingByUser.put(userId, reqId);

        // TODO(3주차): [필요 모듈] 점수 기반 매칭 모듈 (알고리즘 담당)
        //  - 역할: 새 요청과 대기열을 받아 함께 탈 그룹을 고름
        //          (경로 겹침, 출발 시간, 우회 거리 가중치로 점수 계산)
        //  - 입력: 새 요청 + 현재 대기열 / 출력: 매칭된 요청 ID 목록(본인 포함)
        //  - 지금은 규칙 기반(CarpoolAlgorithm.findMatchGroup)을 임시로 호출함.
        //    점수 기반 모듈이 나오면 아래 findMatchedIds() 안의 호출만 교체하면 됨.
        List<Long> matchedIds = findMatchedIds(request);

        // 확정 직전 재검증: 아직 대기열에 있는 요청만 남김
        List<RideRequestDto> candidates = new ArrayList<>();
        for (Long id : matchedIds) {
            RideRequestDto r = waiting.get(id);
            if (r != null) {
                candidates.add(r);
            }
        }
        // 서버 A 조건 적용: 그룹 내 모든 쌍 거리·시간 검사, partnerType, maxPassengers
        List<RideRequestDto> confirmed = refineGroup(request, candidates, LocalDateTime.now());

        if (confirmed.size() >= 2) {
            confirmGroup(confirmed);
        } else {
            RideResponseDto res = RideResponseDto.of(MatchStatus.WAITING,
                    String.format("대기 등록 완료 (현재 대기 %d건)", waiting.size()), userId, reqId);
            push(userId, res);
        }
    }

    /** 매칭 모듈 호출 지점 (현재: 규칙 기반 임시 호출) */
    private List<Long> findMatchedIds(RideRequestDto request) {
        List<double[]> waitingList = new ArrayList<>();
        List<LocalDateTime> waitingTimes = new ArrayList<>();
        for (Map.Entry<Long, RideRequestDto> e : waiting.entrySet()) {
            waitingList.add(e.getValue().toAlgorithmArray(e.getKey()));
            waitingTimes.add(e.getValue().getDepartureTime());
        }
        return CarpoolAlgorithm.findMatchGroup(
                request.getRequestId(),
                request.getStartLat(), request.getStartLng(),
                request.getEndLat(), request.getEndLng(),
                request.getDepartureTime(), request.getPassengerCount(),
                waitingList, waitingTimes);
    }

    // ---------- 조건 필터 / 반경 확대 ----------

    /** 대기 시간에 따른 반경 확대 단계 (0 = 기본 반경) */
    private int widenLevel(RideRequestDto r, LocalDateTime now) {
        long waited = Duration.between(r.getCreatedAt(), now).toMinutes();
        return (int) Math.min(MAX_WIDEN_LEVEL, Math.max(0, waited / WIDEN_STEP_MINUTES));
    }

    /** 두 요청이 시간·출발지·도착지 범위 안인지. 둘 중 더 오래 기다린 쪽의 확대 반경을 적용 */
    private boolean withinRange(RideRequestDto a, RideRequestDto b, LocalDateTime now) {
        long timeDiff = Math.abs(Duration.between(a.getDepartureTime(), b.getDepartureTime()).toMinutes());
        if (timeDiff > TIME_WINDOW_MINUTES) return false;

        int level = Math.max(widenLevel(a, now), widenLevel(b, now));
        double originLimit = BASE_ORIGIN_RADIUS * (1 + level);
        double destLimit = BASE_DEST_RADIUS * (1 + level);

        double originDist = CarpoolAlgorithm.getDistanceMeters(
                a.getStartLat(), a.getStartLng(), b.getStartLat(), b.getStartLng());
        double destDist = CarpoolAlgorithm.getDistanceMeters(
                a.getEndLat(), a.getEndLng(), b.getEndLat(), b.getEndLng());
        return originDist <= originLimit && destDist <= destLimit;
    }

    /** partnerType 조건: SAME_TYPE를 선택한 쪽은 같은 memberType과만 탑승 */
    private boolean partnerOk(RideRequestDto a, RideRequestDto b) {
        PartnerType pa = a.resolvePartnerType();
        PartnerType pb = b.resolvePartnerType();
        if (pa == PartnerType.ANY && pb == PartnerType.ANY) return true;
        MemberProfile profA = profileProvider.get(a.getUserId());
        MemberProfile profB = profileProvider.get(b.getUserId());
        boolean sameType = profA.memberType() == profB.memberType();
        if (pa == PartnerType.SAME_TYPE && !sameType) return false;
        if (pb == PartnerType.SAME_TYPE && !sameType) return false;
        return true;
    }

    /**
     * 후보 중에서 본인과 함께 탈 수 있는 그룹을 확정 가능한 형태로 추림.
     * 그룹원 모두와의 쌍 검사(범위·partnerType) + 총 인원이 그룹원 maxPassengers 최솟값 이하.
     */
    private List<RideRequestDto> refineGroup(RideRequestDto me, List<RideRequestDto> candidates, LocalDateTime now) {
        List<RideRequestDto> group = new ArrayList<>();
        group.add(me);
        int total = me.getPassengerCount();
        int cap = me.resolveMaxPassengers();

        for (RideRequestDto c : candidates) {
            if (c.getRequestId() == me.getRequestId()) continue;

            int newTotal = total + c.getPassengerCount();
            int newCap = Math.min(cap, c.resolveMaxPassengers());
            if (newTotal > newCap) continue;

            boolean ok = true;
            for (RideRequestDto m : group) {
                if (!withinRange(m, c, now) || !partnerOk(m, c)) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;

            group.add(c);
            total = newTotal;
            cap = newCap;
        }
        return group;
    }

    /**
     * 30초마다: 오래 기다린 요청(반경 확대 단계 1 이상)을 넓힌 반경으로 재매칭.
     * TODO(3주차): [필요 모듈] 반경 확대 매칭을 알고리즘 모듈이 지원하면(반경을 인자로 받는 형태)
     *  refineGroup 대신 해당 모듈 호출로 교체. 지금은 서버 A에서 거리 검사를 직접 수행함.
     */
    @Scheduled(fixedDelay = 30_000)
    public synchronized void rematchWaiting() {
        LocalDateTime now = LocalDateTime.now();
        for (RideRequestDto r : new ArrayList<>(waiting.values())) {
            if (!waiting.containsKey(r.getRequestId())) continue; // 앞선 재매칭에서 이미 확정됨
            if (widenLevel(r, now) == 0) continue;

            List<RideRequestDto> group = refineGroup(r, new ArrayList<>(waiting.values()), now);
            if (group.size() >= 2) {
                confirmGroup(group);
            }
        }
    }

    private void confirmGroup(List<RideRequestDto> members) {
        int totalPassengers = 0;
        int bestDistance = 0, bestDuration = 0, bestFare = 0;

        for (RideRequestDto m : members) {
            waiting.remove(m.getRequestId());
            waitingByUser.remove(m.getUserId());
            totalPassengers += m.getPassengerCount();

            // TODO(3주차): [필요 모듈] 경유 순서·경로·요금 계산 모듈 (알고리즘 담당)
            //  - 역할: 그룹원의 승·하차 경유 순서를 정하고 그룹 전체 경로를 계산
            //  - 입력: 확정된 그룹원 목록 / 출력: 경유 순서, 총 거리, 예상 시간, 총 요금
            //  - 지금은 그룹원 중 가장 긴 경로 하나로 임시 계산함. 모듈이 나오면
            //    이 반복문과 아래 요금 계산을 해당 모듈 결과로 교체.
            int[] route = CarpoolAlgorithm.estimateRouteAndFare(
                    m.getStartLat(), m.getStartLng(), m.getEndLat(), m.getEndLng());
            if (route[2] >= bestFare) {
                bestDistance = route[0];
                bestDuration = route[1];
                bestFare = route[2];
            }
        }

        int split = CarpoolAlgorithm.calculateSplitFare(bestFare, Math.max(1, totalPassengers));
        RideGroup group = new RideGroup(groupIdGen.getAndIncrement(), members, bestFare, split,
                bestDistance, bestDuration);
        groups.put(group.getGroupId(), group);
        for (RideRequestDto m : members) {
            groupByUser.put(m.getUserId(), group.getGroupId());
        }

        pushGroup(group, "매칭 완료");
    }

    // ---------- 취소 / 만료 ----------

    public synchronized void cancelRequest(String userId) {
        Long reqId = waitingByUser.remove(userId);
        if (reqId == null) {
            push(userId, RideResponseDto.of(MatchStatus.ERROR, "취소할 대기 요청이 없습니다.", userId, null));
            return;
        }
        waiting.remove(reqId);
        push(userId, RideResponseDto.of(MatchStatus.CANCELED, "요청이 취소되었습니다.", userId, reqId));
    }

    /** 30초마다 만료된 대기 요청 정리 (TaxisharingApplication에 @EnableScheduling 필요) */
    @Scheduled(fixedDelay = 30_000)
    public synchronized void expireOldRequests() {
        LocalDateTime now = LocalDateTime.now();
        Iterator<RideRequestDto> it = waiting.values().iterator();
        while (it.hasNext()) {
            RideRequestDto r = it.next();
            boolean waitedTooLong = Duration.between(r.getCreatedAt(), now).toMinutes() >= MAX_WAIT_MINUTES;
            boolean timeWindowPassed = now.isAfter(r.getDepartureTime().plusMinutes(TIME_WINDOW_MINUTES));
            if (waitedTooLong || timeWindowPassed) {
                it.remove();
                waitingByUser.remove(r.getUserId());
                push(r.getUserId(), RideResponseDto.of(MatchStatus.EXPIRED,
                        "매칭 상대를 찾지 못해 요청이 만료되었습니다.", r.getUserId(), r.getRequestId()));
            }
        }
    }

    // ---------- 상태 관리 ----------

    public synchronized void updateGroupStatus(long groupId, MatchStatus next) {
        RideGroup group = groups.get(groupId);
        if (group == null || next == null) return;

        if (!group.getStatus().canTransitionTo(next)) {
            String msg = String.format("상태를 %s에서 %s(으)로 변경할 수 없습니다.",
                    group.getStatus().getLabel(), next.getLabel());
            for (RideRequestDto m : group.getMembers()) {
                push(m.getUserId(), RideResponseDto.of(MatchStatus.ERROR, msg, m.getUserId(), m.getRequestId()));
            }
            return;
        }

        group.setStatus(next);
        pushGroup(group, "상태 변경: " + next.getLabel());

        if (next == MatchStatus.COMPLETED || next == MatchStatus.CANCELED) {
            for (RideRequestDto m : group.getMembers()) {
                groupByUser.remove(m.getUserId());
            }
            groups.remove(groupId);
        }
    }

    // ---------- 푸시 ----------

    private void pushGroup(RideGroup group, String message) {
        List<String> memberIds = new ArrayList<>();
        List<MemberInfoDto> memberInfos = new ArrayList<>();
        for (RideRequestDto m : group.getMembers()) {
            memberIds.add(m.getUserId());
            MemberProfile prof = profileProvider.get(m.getUserId());
            memberInfos.add(new MemberInfoDto(m.getUserId(), prof.memberType(), prof.avgRating()));
        }

        for (RideRequestDto m : group.getMembers()) {
            RideResponseDto res = RideResponseDto.of(group.getStatus(), message, m.getUserId(), m.getRequestId());
            res.setGroupId(group.getGroupId());
            res.setMemberUserIds(memberIds);
            res.setMembers(memberInfos);
            res.setTotalFare(group.getTotalFare());
            res.setSplitFare(group.getSplitFare());
            res.setDistanceMeters(group.getDistanceMeters());
            res.setDurationSeconds(group.getDurationSeconds());
            push(m.getUserId(), res);
        }
    }

    private void push(String userId, RideResponseDto response) {
        if (userId == null || userId.isBlank()) return;
        messaging.convertAndSend("/sub/match/" + userId, response);
    }
}
