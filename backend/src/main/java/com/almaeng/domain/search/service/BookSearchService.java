package com.almaeng.domain.search.service;

import com.almaeng.domain.book.document.BookDocument;
import com.almaeng.domain.book.dto.BookResponse;
import com.almaeng.domain.book.dto.BookSuggestionResponse;
import com.almaeng.domain.book.entity.Book;
import com.almaeng.domain.book.repository.BookRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.Criteria;
import org.springframework.data.elasticsearch.core.query.CriteriaQuery;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class BookSearchService {

    private final BookRepository bookRepository;
    private final ElasticsearchOperations elasticsearchOperations;

    // 도서 검색 자동완성
    public List<BookSuggestionResponse> getSuggestions(String keyword) {

        if (keyword == null || keyword.trim().isEmpty()) {
            return List.of();
        }

        StopWatch sw = new StopWatch("Suggestion Performance");

        try {
            sw.start("ES Suggestion");

            // ES 검색
            Criteria criteria = new Criteria("title").matches(keyword)
                    .or(new Criteria("author").matches(keyword));

            CriteriaQuery query = new CriteriaQuery(criteria);
            query.setPageable(PageRequest.of(0, 5)); // 5개 제한

            SearchHits<BookDocument> searchHits = elasticsearchOperations.search(query, BookDocument.class);

            sw.stop();
            log.info(">> [자동완성-ES] 키워드: '{}', 소요 시간: {} ms", keyword, sw.getLastTaskTimeMillis());

            return searchHits.getSearchHits().stream()
                    .map(hit -> BookSuggestionResponse.fromDocument(hit.getContent())) // Document용 DTO 변환 메서드 필요
                    .toList();
        } catch (Exception e) {
            if (sw.isRunning()) {
                sw.stop();
            }

            log.error("[ES 장애] 자동완성 DB 우회 동작. 키워드: {}, 사유: {}", keyword, e.getMessage());

            sw.start("DB Suggestion Fallback");

            // 띄어쓰기 무시 및 대소문자 무시를 위한 전처리
            String processedKeyword = keyword.replaceAll("\\s+", "").toLowerCase();
            List<Book> books = bookRepository.findSuggestionsByKeyword(processedKeyword, PageRequest.of(0, 5));

            sw.stop();

            log.warn(">> [자동완성-DB] 우회 소요 시간: {} ms", sw.getLastTaskTimeMillis());

            return books.stream()
                    .map(BookSuggestionResponse::from)
                    .toList();
        }
    }


    // 도서 검색 결과
    public Slice<BookResponse> searchBooks(String keyword, String sort, Pageable pageable) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return Page.empty();
        }

        StopWatch sw = new StopWatch("Main Search Performance");

        try {

            sw.start("ES Main Search");

            // 검색 조건 설정
            Criteria criteria = new Criteria("title").matches(keyword)
                    .or(new Criteria("author").matches(keyword));

            CriteriaQuery query = new CriteriaQuery(criteria);
            query.setPageable(pageable);
            
            // 정렬
            if ("latest".equals(sort)) {
                query.addSort(Sort.by(Sort.Order.desc("publishedDate")));
            } else if ("rating".equals(sort)) {
                query.addSort(Sort.by(Sort.Order.desc("averageRating")));
            }

            // ES 검색
            SearchHits<BookDocument> searchHits = elasticsearchOperations.search(query, BookDocument.class);
            sw.stop();

            log.info(">> [메인검색-ES] 키워드: '{}', 정렬: {}, 소요 시간: {} ms", keyword, sort, sw.getLastTaskTimeMillis());

            // 결과 변환
            List<BookResponse> responses = searchHits.getSearchHits().stream()
                    .map(hit -> BookResponse.fromDocument(hit.getContent()))
                    .toList();

            // 무한 스크롤용 hasNext 계산
            boolean hasNext = responses.size() >= pageable.getPageSize();

            return new SliceImpl<>(responses, pageable, hasNext);

        } catch (Exception e) {
            if (sw.isRunning()) {
                sw.stop();
            }

            log.error("[ES 장애] 메인 검색 DB 우회. 키워드: {}, 사유: {}", keyword, e.getMessage());

            sw.start("DB Main Search Fallback");
            String processedKeyword = keyword.replaceAll("\\s+", "").toLowerCase();
            Slice<Book> dbResults = bookRepository.searchBooksByKeyword(processedKeyword, sort, pageable);
            sw.stop();

            log.warn(">> [메인검색-DB] 우회 소요 시간: {} ms", sw.getLastTaskTimeMillis());

            return dbResults.map(BookResponse::from);
        }
    }


}
