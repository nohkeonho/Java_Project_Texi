package taxi.app;

import java.util.List;

/**
 * 결제 완료 화면에 보여 줄 "영수증" 한 장.
 *
 * MatchView 는 매칭 진행 중(제안·탑승중)에 쓰는 정보이고,
 * 이 클래스는 하차가 끝난 뒤 "얼마 냈고, 혼자 탔을 때보다 얼마 아꼈는지" 만 모아 둔다.
 * 값은 모두 DB 에 저장된 매칭 기록에서 읽어 오므로 화면이 마음대로 숫자를 만들지 않는다.
 */
public class RideReceipt {

    private final String originName;     // 내가 탄 곳 (정식 장소 이름)
    private final String destinationName;
    private final int myFare;            // 내가 낸 금액 (분담 금액)
    private final int totalFare;         // 택시 전체 요금
    private final int soloFare;          // 같은 경로를 혼자 탔다면 낼 예상 요금
    private final int riderCount;        // 나를 포함한 탑승 인원
    private final int totalDistanceM;    // 택시 전체 이동 거리(m)
    private final List<MatchView.Rider> partners;   // 나를 뺀 동승자 (평점·신고 대상)

    RideReceipt(String originName, String destinationName, int myFare, int totalFare,
                int soloFare, int riderCount, int totalDistanceM, List<MatchView.Rider> partners) {
        this.originName = originName;
        this.destinationName = destinationName;
        this.myFare = myFare;
        this.totalFare = totalFare;
        this.soloFare = soloFare;
        this.riderCount = riderCount;
        this.totalDistanceM = totalDistanceM;
        this.partners = List.copyOf(partners);   // 밖에서 목록을 바꿔도 영수증은 그대로 (읽기 전용 복사본)
    }

    public String getOriginName() { return originName; }
    public String getDestinationName() { return destinationName; }
    public int getMyFare() { return myFare; }
    public int getTotalFare() { return totalFare; }
    public int getSoloFare() { return soloFare; }
    public int getRiderCount() { return riderCount; }
    public int getTotalDistanceM() { return totalDistanceM; }
    public List<MatchView.Rider> getPartners() { return partners; }

    /** 혼자 탔을 때보다 아낀 금액. 우회 때문에 오히려 더 냈다면 0 으로 본다. */
    public int getSavedAmount() {
        return Math.max(0, soloFare - myFare);
    }

    /** 절약률(%). 혼자 요금이 0 이면 나눗셈을 할 수 없으니 0. */
    public int getSavedPercent() {
        if (soloFare <= 0) {
            return 0;
        }
        return (int) Math.round(getSavedAmount() * 100.0 / soloFare);
    }

    @Override
    public String toString() {
        return String.format("%s → %s : 내 몫 %,d원 / 혼자 %,d원 (%d%% 절약), %d명",
                originName, destinationName, myFare, soloFare, getSavedPercent(), riderCount);
    }
}
