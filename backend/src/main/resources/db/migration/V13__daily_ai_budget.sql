-- Aggregate only. Deleting an account must not replenish the provider budget.
CREATE TABLE ai_daily_budget (
    usage_day date NOT NULL,
    operation varchar(16) NOT NULL CHECK (operation IN ('ASK', 'INDEX')),
    units integer NOT NULL CHECK (units > 0),
    PRIMARY KEY (usage_day, operation)
);

-- Include today's reservations if upgrading while AI is already enabled.
INSERT INTO ai_daily_budget (usage_day, operation, units)
SELECT (created_at AT TIME ZONE 'UTC')::date, operation, sum(units)
FROM research_usage
WHERE created_at >= date_trunc('day', now(), 'UTC')
GROUP BY 1, 2;
