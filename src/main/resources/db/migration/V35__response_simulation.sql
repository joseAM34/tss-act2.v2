-- Simulación de respuestas: lotes de envíos generados con un generador pseudoaleatorio desde el espacio de una encuesta.
-- Cada envío del lote es un envío normal de la versión publicada y queda clasificado SINTETICO por una revisión
-- administrativa trazable (wrangling_origin_classification). El lote conserva generador, semilla y parámetros.
CREATE TABLE response_simulation (
    id VARCHAR(36) PRIMARY KEY,
    version_id VARCHAR(36) NOT NULL REFERENCES survey_version(id),
    generator VARCHAR(16) NOT NULL CHECK (generator IN ('MIXTO', 'MULTIPLICATIVO', 'RANDOM')),
    seed BIGINT NOT NULL CHECK (seed >= 0),
    seed_assigned BOOLEAN NOT NULL,
    multiplier_a BIGINT,
    increment_c BIGINT,
    modulus_m BIGINT,
    probability_rule VARCHAR(16) NOT NULL CHECK (probability_rule IN ('IGUALES')),
    requested_count INTEGER NOT NULL CHECK (requested_count BETWEEN 1 AND 500),
    created_count INTEGER NOT NULL CHECK (created_count >= 0),
    rejected_attempts INTEGER NOT NULL CHECK (rejected_attempts >= 0),
    numbers_used BIGINT NOT NULL CHECK (numbers_used >= 0),
    period_detected BIGINT,
    actor VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    deleted_at TIMESTAMP WITH TIME ZONE,
    deleted_by VARCHAR(100),
    deleted_count INTEGER,
    CONSTRAINT ck_response_simulation_deleted CHECK ((deleted_at IS NULL) = (deleted_by IS NULL)
        AND (deleted_at IS NULL) = (deleted_count IS NULL))
);
CREATE INDEX idx_response_simulation_version ON response_simulation(version_id, created_at);

-- Envíos de cada lote. Al eliminar el lote se borran sus envíos y estas filas; el lote queda marcado como eliminado.
CREATE TABLE response_simulation_member (
    simulation_id VARCHAR(36) NOT NULL REFERENCES response_simulation(id),
    response_id VARCHAR(36) NOT NULL UNIQUE REFERENCES survey_response(id),
    position INTEGER NOT NULL CHECK (position >= 1),
    PRIMARY KEY (simulation_id, position)
);
