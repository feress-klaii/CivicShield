-- Same tables as the ones Hibernate created before Flyway.
CREATE TABLE users (
    id            UUID                        NOT NULL PRIMARY KEY,
    email         VARCHAR(255)                NOT NULL UNIQUE,
    password_hash VARCHAR(255)                NOT NULL,
    first_name    VARCHAR(100)                NOT NULL,
    last_name     VARCHAR(100)                NOT NULL,
    role          VARCHAR(20)                 NOT NULL CHECK (role IN ('CITIZEN', 'OPERATOR', 'ADMIN')),
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    enabled       BOOLEAN                     NOT NULL
);

-- No foreign keys: an audit line must stay even if an account is removed.
CREATE TABLE user_role_audits (
    id             UUID                        NOT NULL PRIMARY KEY,
    actor_id       UUID                        NOT NULL,
    target_user_id UUID                        NOT NULL,
    previous_role  VARCHAR(20)                 NOT NULL CHECK (previous_role IN ('CITIZEN', 'OPERATOR', 'ADMIN')),
    new_role       VARCHAR(20)                 NOT NULL CHECK (new_role IN ('CITIZEN', 'OPERATOR', 'ADMIN')),
    changed_at     TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
