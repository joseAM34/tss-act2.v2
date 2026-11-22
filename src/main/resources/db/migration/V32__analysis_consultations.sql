CREATE TABLE analysis_consultation (
    id VARCHAR(36) PRIMARY KEY,
    analysis_id VARCHAR(36) NOT NULL REFERENCES survey_general_analysis(id) ON DELETE CASCADE,
    cross_id VARCHAR(36) REFERENCES survey_general_cross(id) ON DELETE CASCADE,
    actor VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    definition_json TEXT NOT NULL,
    definition_hash VARCHAR(64) NOT NULL,
    UNIQUE (analysis_id, definition_hash)
);
