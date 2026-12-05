package com.quantedge.backend.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.entity.BacktestRun;
import com.quantedge.backend.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface BacktestRunRepository extends JpaRepository<BacktestRun, UUID> {

    List<BacktestRun> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    Optional<BacktestRun> findByIdAndUser(UUID id, User user);

    /** Deletes all but the user's newest {@code keep} runs. */
    @Modifying
    @Transactional
    @Query(
            value = "DELETE FROM backtest_runs WHERE user_id = :userId AND id NOT IN ("
                    + "SELECT id FROM backtest_runs WHERE user_id = :userId ORDER BY created_at DESC LIMIT :keep)",
            nativeQuery = true)
    int deleteAllButNewest(@Param("userId") UUID userId, @Param("keep") int keep);
}
