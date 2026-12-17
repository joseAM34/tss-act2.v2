-- CP-C4-38: posibles envíos duplicados para revisión administrativa.
-- Una coincidencia no demuestra la misma persona: nunca se borra ni se fusiona un envío desde aquí.
CREATE TABLE response_duplicate_review (
    id VARCHAR(36) PRIMARY KEY,
    response_id VARCHAR(36) NOT NULL REFERENCES survey_response(id) ON DELETE CASCADE,
    matched_response_id VARCHAR(36) NOT NULL REFERENCES survey_response(id) ON DELETE CASCADE,
    signals_json TEXT NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDIENTE', 'DUPLICADO', 'DISTINTOS')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reviewed_by VARCHAR(100),
    reviewed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_response_duplicate_pair UNIQUE (response_id, matched_response_id),
    CONSTRAINT ck_response_duplicate_distinct CHECK (response_id <> matched_response_id),
    CONSTRAINT ck_response_duplicate_review CHECK ((status = 'PENDIENTE') = (reviewed_at IS NULL))
);
CREATE INDEX idx_response_duplicate_status ON response_duplicate_review(status);
