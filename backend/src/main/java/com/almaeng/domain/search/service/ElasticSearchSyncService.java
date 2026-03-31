package com.almaeng.domain.search.service;

import com.almaeng.domain.book.document.BookDocument;
import com.almaeng.domain.book.entity.Book;
import com.almaeng.domain.book.repository.BookRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ElasticSearchSyncService {

    private final BookRepository bookRepository;
    private final ElasticsearchOperations elasticsearchOperations;

    @Transactional(readOnly = true)
    public String syncBooksToElasticsearch() {
        // 1. 인덱스 생성 및 매핑
        IndexOperations indexOps = elasticsearchOperations.indexOps(BookDocument.class);
        if (!indexOps.exists()) {
            indexOps.create();
            indexOps.putMapping(indexOps.createMapping(BookDocument.class));
            log.info("[ES Sync] 'books' 인덱스가 새로 생성되었습니다.");
        }

        // 2. 페이징 설정
        int pageSize = 1000;
        long totalBooks = bookRepository.count();
        int totalPages = (int) Math.ceil((double) totalBooks / pageSize);
        int syncCount = 0;

        log.info("[ES Sync] 총 {}개의 데이터를 동기화 시작합니다. (페이지당 {}건)", totalBooks, pageSize);

        for (int i = 0; i < totalPages; i++) {
            // DB에서 1000건씩 조회
            Page<Book> bookPage = bookRepository.findAll(PageRequest.of(i, pageSize));
            List<Book> books = bookPage.getContent();

            // Book(Entity) -> BookDocument(ES 문서)로 변환
            List<BookDocument> documents = books.stream()
                    .map(book -> BookDocument.builder()
                            .id(book.getId())
                            .slug(book.getSlug())
                            .title(book.getTitle())
                            .author(book.getAuthor())
                            .isbn(book.getIsbn())
                            .publishedDate(book.getPublishedDate())
                            .averageRating(book.getAverageRating() != null ? book.getAverageRating().doubleValue() : 0.0)
                            .coverImageUrl(book.getCoverImageUrl())
                            .build())
                    .collect(Collectors.toList());

            // ES에 1000건씩 일괄 저장 (Bulk 저장 효과)
            elasticsearchOperations.save(documents);

            syncCount += documents.size();
            log.info("[ES Sync] 동기화 진행 중... {} / {}", syncCount, totalBooks);
        }

        log.info("[ES Sync] 모든 도서 데이터({}) 동기화 완료!", syncCount);
        return "성공: 총 " + syncCount + "개의 도서 데이터가 ES에 동기화되었습니다.";
    }
}
