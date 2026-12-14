package taxi.gui;

/**
 * 화면(Panel)이 "보일 때마다" 할 일이 있으면 이 인터페이스를 구현한다.
 *
 * [왜 필요한가]
 *   CardLayout 은 화면을 미리 다 만들어 두고 보여 줄 카드만 바꾼다.
 *   그래서 생성자나 addNotify() 는 프로그램 시작 때 한 번만 실행되고, 화면을 다시 열어도 다시 실행되지 않는다.
 *   TaxiSharePrototype.showScreen() 이 화면을 바꿀 때마다 onShow() 를 불러 주므로,
 *   여기서 DB 의 최신 내용을 다시 읽어 오면 된다.
 */
public interface ScreenListener {
    void onShow();
}
