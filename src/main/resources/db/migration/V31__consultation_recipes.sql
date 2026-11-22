CREATE TABLE consultation_recipe (
    id VARCHAR(36) PRIMARY KEY,
    actor VARCHAR(100) NOT NULL,
    name VARCHAR(200) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    definition_json TEXT NOT NULL,
    definition_hash VARCHAR(64) NOT NULL
);

CREATE INDEX consultation_recipe_actor_created ON consultation_recipe (actor, created_at);
