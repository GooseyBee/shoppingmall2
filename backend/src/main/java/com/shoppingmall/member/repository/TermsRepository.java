package com.shoppingmall.member.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.shoppingmall.member.domain.Terms;

/** 약관(terms) 조회 */
public interface TermsRepository extends JpaRepository<Terms, Long> {

    /** 유형마다 시행일이 지난 가장 높은 버전 = 현재 약관 */
    @Query("""
            select t from Terms t
            where t.termsTypeCode in :types and t.effectiveAt <= :now
              and t.termsVersion = (select max(x.termsVersion) from Terms x
                                    where x.termsTypeCode = t.termsTypeCode and x.effectiveAt <= :now)
            """)
    List<Terms> findCurrent(List<String> types, LocalDateTime now);
}
