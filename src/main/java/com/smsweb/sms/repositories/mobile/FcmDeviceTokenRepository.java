package com.smsweb.sms.repositories.mobile;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import com.smsweb.sms.models.mobile.FcmDeviceToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FcmDeviceTokenRepository extends JpaRepository<FcmDeviceToken, Long> {

    // One token can now have several rows (one per family/sibling student) —
    // see FcmDeviceToken's class doc. findByToken (singular) is gone on
    // purpose; use one of these instead depending on what you need.

    Optional<FcmDeviceToken> findByTokenAndAcademicStudent_Id(String token, Long academicStudentId);

    boolean existsByTokenAndAcademicStudent_Id(String token, Long academicStudentId);

    List<FcmDeviceToken> findAllByToken(String token);

    List<FcmDeviceToken> findAllByAcademicStudent_Id(Long academicStudentId);

    void deleteByToken(String token);

    /** One query for a whole push batch, instead of one per student. */
    @Query("SELECT t.token, t.academicStudent.id FROM FcmDeviceToken t WHERE t.academicStudent.id IN :academicStudentIds")
    List<Object[]> findTokensByAcademicStudentIds(@Param("academicStudentIds") List<Long> academicStudentIds);

    /** Dead-token cleanup from the push sender thread, which has no surrounding transaction. */
    @Transactional
    @Modifying
    @Query("DELETE FROM FcmDeviceToken t WHERE t.token IN :tokens")
    int deleteAllByTokenIn(@Param("tokens") List<String> tokens);
}
