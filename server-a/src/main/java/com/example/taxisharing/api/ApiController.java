package com.example.taxisharing.api;

import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import taxi.server.ApiDispatcher;

/**
 * Swing 앱(RemoteAppService)의 요청을 받는 창구.  (4주차: 서버 A 를 통합 앱에 연결)
 *
 *   Swing 앱 ──POST /api/login, /api/findMatch ...──▶ 이 컨트롤러 ──▶ ApiDispatcher ──▶ AppService ──▶ MySQL
 *
 * [하는 일] 주소의 기능 이름, Authorization 머리글, 본문을 꺼내 ApiDispatcher 에 넘기고 결과를 그대로 돌려준다.
 *   실제 처리(토큰 확인, 매칭, 오류 문구)는 Texi 프로젝트의 ApiDispatcher 가 한다.
 *   그래서 JDK 내장 서버(TaxiServer)와 이 Spring 서버는 앱 입장에서 완전히 똑같이 동작한다.
 *
 * [기존 서버 A 기능과의 관계] STOMP(/ws, /pub, /sub) 쪽 코드는 그대로 두었다. 주소가 겹치지 않는다.
 */
@RestController
public class ApiController {

    /** UTF-8 JSON. 한글이 깨지지 않게 문자 집합을 직접 적는다. */
    private static final MediaType JSON_UTF8 = new MediaType("application", "json", StandardCharsets.UTF_8);

    private final ApiDispatcher dispatcher;

    /** Spring 이 ApiConfig 에서 만든 ApiDispatcher 를 넣어 준다 (생성자 주입) */
    public ApiController(ApiDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    /**
     * /api/기능이름 으로 오는 모든 요청.
     * GET 도 받아서 넘기는 이유: "POST 로 요청해 주세요" 같은 안내를 ApiDispatcher 가 똑같이 만들게 하려고.
     * 본문을 byte[] 로 받아 직접 UTF-8 로 바꾼다 (요청마다 문자 집합 설정이 달라도 한글이 깨지지 않게).
     */
    @RequestMapping("/api/{name}")
    public ResponseEntity<byte[]> call(@PathVariable("name") String name,
                                       HttpMethod method,
                                       @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                       @RequestBody(required = false) byte[] body) {
        String text = (body == null) ? "" : new String(body, StandardCharsets.UTF_8);
        ApiDispatcher.ApiResult r = dispatcher.handle(name, method.name(), auth, text);
        return ResponseEntity.status(r.status())
                .contentType(JSON_UTF8)
                .body(r.json().getBytes(StandardCharsets.UTF_8));
    }
}
