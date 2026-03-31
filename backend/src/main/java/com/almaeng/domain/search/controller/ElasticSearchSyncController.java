package com.almaeng.domain.search.controller;

import com.almaeng.domain.search.service.ElasticSearchSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/search")
@RequiredArgsConstructor
public class ElasticSearchSyncController {

    private final ElasticSearchSyncService syncService;

    // ES 데이터 동기화 수동 트리거 API
    @PostMapping("/sync")
    public ResponseEntity<String> syncDataToElasticsearch() {
        String result = syncService.syncBooksToElasticsearch();
        return ResponseEntity.ok(result);
    }
}