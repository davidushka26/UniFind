ALTER TABLE lost_found.claims
    ADD COLUMN meeting_campus VARCHAR(16)
    CHECK (meeting_campus IN ('Кронва', 'Ломо', 'Вязьма'));
