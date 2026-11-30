package com.linkly.link.repository;

import com.linkly.link.entity.Link;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LinkRepository extends JpaRepository<Link, Long> {

    Optional<Link> findByCode(String code);

    Optional<Link> findByCodeAndUser_IdAndDeletedAtIsNull(String code, Long userId);

    Page<Link> findAllByUser_IdAndDeletedAtIsNull(Long userId, Pageable pageable);

    @Query(
            value = """
                    select link from Link link
                    where link.user.id = :userId
                      and link.deletedAt is null
                      and (
                          lower(link.code) like lower(concat('%', :query, '%'))
                          or lower(link.longUrl) like lower(concat('%', :query, '%'))
                      )
                    """,
            countQuery = """
                    select count(link) from Link link
                    where link.user.id = :userId
                      and link.deletedAt is null
                      and (
                          lower(link.code) like lower(concat('%', :query, '%'))
                          or lower(link.longUrl) like lower(concat('%', :query, '%'))
                      )
                    """)
    Page<Link> searchByUserId(
            @Param("userId") Long userId,
            @Param("query") String query,
            Pageable pageable);
}
