package com.example.taxisharing.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * (선택) 장소 검색 프록시: 클라이언트 -> 서버 A -> 카카오 로컬 API.
 * API 키를 서버에만 두기 위한 용도. application.properties에 kakao.rest-api-key=... 설정 필요.
 * 지도 API 제공사가 카카오가 아니면 URL·헤더만 교체.
 */
@RestController
@RequestMapping("/api")
public class PlaceSearchController {

    private static final String KAKAO_KEYWORD_URL = "https://dapi.kakao.com/v2/local/search/keyword.json";

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${kakao.rest-api-key:}")
    private String apiKey;

    @GetMapping("/places")
    public ResponseEntity<String> search(@RequestParam String query,
                                         @RequestParam(defaultValue = "10") int size) {
        if (query == null || query.isBlank() || query.length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "query는 1~50자여야 합니다.");
        }
        if (size < 1 || size > 15) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "size는 1~15 사이여야 합니다.");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "지도 API 키가 설정되지 않았습니다.");
        }

        URI uri = UriComponentsBuilder.fromUriString(KAKAO_KEYWORD_URL)
                .queryParam("query", query.trim())
                .queryParam("size", size)
                .build().encode().toUri();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "KakaoAK " + apiKey);

        try {
            ResponseEntity<String> res = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            return ResponseEntity.status(res.getStatusCode())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(res.getBody());
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "장소 검색 서버 호출에 실패했습니다.");
        }
    }
}
