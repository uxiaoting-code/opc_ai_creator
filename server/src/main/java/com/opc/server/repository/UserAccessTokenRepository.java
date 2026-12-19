package com.opc.server.repository;

import com.opc.server.entity.UserAccessToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserAccessTokenRepository extends JpaRepository<UserAccessToken, Long> {

    List<UserAccessToken> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Optional<UserAccessToken> findByIdAndUserId(Long id, Long userId);

    Optional<UserAccessToken> findByTokenHash(String tokenHash);
}
