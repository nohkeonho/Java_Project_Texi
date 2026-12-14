package com.example.taxisharing.api;

import java.io.File;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;

import taxi.db.ConfigFiles;
import taxi.server.ApiDispatcher;

/**
 * 통합 앱 연결용 설정.
 *  - ApiDispatcher 를 서버 전체에서 하나만 만든다 (로그인 정보를 들고 있으므로 하나여야 한다).
 *  - 1분마다 만료 처리·오래된 로그인 정리를 한다. (@EnableScheduling 은 TaxisharingApplication 에 있음)
 *  - 푸시 알림: 조원이 만든 STOMP 브로커(WebSocketConfig 의 /sub)로 "매칭이 바뀌었어요" 신호를 보낸다.
 *    RideQueueService 가 /sub/match/{userId} 로 보내는 것과 같은 방법(SimpMessagingTemplate)이다.
 */
@Configuration
public class ApiConfig {

    private ApiDispatcher dispatcher;

    /**
     * @param messaging Spring 이 만들어 둔 STOMP 메시지 발송기 (조원의 RideQueueService 도 같은 것을 받아 쓴다)
     */
    @Bean
    public ApiDispatcher apiDispatcher(SimpMessagingTemplate messaging) {
        useTexiConfigFolder();
        dispatcher = new ApiDispatcher();
        // topic 예: /sub/app/무작위키 → 그 주소를 구독한 앱 하나에만 전달된다
        dispatcher.setPushNotifier((topic, json) -> messaging.convertAndSend(topic, json));
        return dispatcher;
    }

    /** 1분마다: 시간이 지난 대기 호출 만료 + 2시간 동안 요청이 없던 로그인 정리 */
    @Scheduled(initialDelay = 0, fixedDelay = 60_000)
    public void housekeeping() {
        if (dispatcher != null) {
            dispatcher.housekeeping();
        }
    }

    /**
     * db.properties·map.properties 는 Texi 폴더에 있다.
     * gradlew bootRun 은 실행 폴더를 Texi 로 맞춰 두었지만(build.gradle), Eclipse 에서 바로 실행하면 실행 폴더가
     * server-a 라서 파일을 못 찾는다. 그럴 때 옆의 ../Texi 폴더를 설정 폴더로 쓴다.
     */
    private static void useTexiConfigFolder() {
        if (System.getProperty(ConfigFiles.DIR_PROPERTY) != null || new File("db.properties").exists()) {
            return;   // 이미 지정했거나, 실행 폴더에 파일이 있음
        }
        File texi = new File("../Texi");
        if (new File(texi, "db.properties").exists()) {
            System.setProperty(ConfigFiles.DIR_PROPERTY, texi.getAbsolutePath());
            System.out.println("[설정] db.properties·map.properties 를 " + texi.getAbsolutePath() + " 에서 읽습니다.");
        } else {
            System.out.println("[설정] db.properties 를 찾지 못했습니다. Texi 폴더에 db.properties 를 만들어 주세요.");
        }
    }
}
