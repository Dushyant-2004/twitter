package com.social.twitter.posting.bookmarks.internal.service;

import com.social.twitter.posting.bookmarks.BookmarkService;
import com.social.twitter.posting.bookmarks.internal.entity.BookmarkEntity;
import com.social.twitter.posting.bookmarks.internal.repository.BookmarkRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class BookmarkServiceImpl implements BookmarkService {

    @Autowired
    private BookmarkRepository bookmarkRepository;

    @Override
    public BookmarkEntity addBookmark(BookmarkEntity bookmarkEntity) {
        return bookmarkRepository.save(bookmarkEntity);
    }

    @Override
    public String removeBookmark(Long bookmarkedByUserId, Long bookmarkedPostId) {
        try {
            Optional<BookmarkEntity> optionalBookmarkEntity = bookmarkRepository.findByBookmarkedPost_PostIdAndBookmarkedByUserId(bookmarkedPostId, bookmarkedByUserId);
            if (optionalBookmarkEntity.isPresent()){
                bookmarkRepository.delete(optionalBookmarkEntity.get());
                return "success";
            }
            else {
                return "not found";
            }
        }
        catch (Exception e){
            log.error("Failed to remove bookmark for user {} on post {}", bookmarkedByUserId, bookmarkedPostId, e);
            return "failure";
        }
    }

    @Override
    public List<BookmarkEntity> getAllBookmarksDescendingOrder(Long userId) {
        return bookmarkRepository.findAllByBookmarkedByUserIdOrderByBookmarkedAtDesc(userId);
    }

    @Override
    public List<BookmarkEntity> findAllByBookmarkedPostId(Long postId) {
        return bookmarkRepository.findAllByBookmarkedPost_PostId(postId);
    }

    @Override
    @Transactional
    public void deleteAllBookmarksByUserId(Long userId) {
        int deletedBookmarks = bookmarkRepository.deleteAllByUserId(userId);
        log.info("Deleted {} bookmark entities for user {}", deletedBookmarks, userId);
    }
}
