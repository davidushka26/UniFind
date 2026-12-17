ALTER TABLE lost_found.posts ADD COLUMN return_operation_id UUID;
ALTER TABLE lost_found.posts ADD CONSTRAINT return_operation_matches_status CHECK (
    return_operation_id IS NULL OR status = 'RETURNED'
);
