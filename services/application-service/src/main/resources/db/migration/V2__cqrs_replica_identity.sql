-- CDC must contain unchanged JSONB/TOAST snapshots on status-only updates.
ALTER TABLE application.applications REPLICA IDENTITY FULL;
ALTER TABLE application.status_history REPLICA IDENTITY FULL;
