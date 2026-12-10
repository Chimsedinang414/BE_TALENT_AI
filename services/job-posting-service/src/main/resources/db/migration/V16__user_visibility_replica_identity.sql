-- Preserve user_id in CDC before-images so user lock/unlock events update the Elasticsearch read model.
ALTER TABLE jobs.user_visibility REPLICA IDENTITY FULL;
