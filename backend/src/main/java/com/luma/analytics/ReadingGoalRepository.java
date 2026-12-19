package com.luma.analytics;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;

public interface ReadingGoalRepository extends EntityStore<ReadingGoal> {
    Optional<ReadingGoal> findByUserIdAndGoalYear(UUID userId, int goalYear);
}
