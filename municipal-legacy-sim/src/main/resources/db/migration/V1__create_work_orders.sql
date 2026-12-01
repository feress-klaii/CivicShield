CREATE SEQUENCE work_order_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE work_orders (
    work_order_id VARCHAR(20)  PRIMARY KEY,
    case_id       VARCHAR(100) NOT NULL UNIQUE,
    status        VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_updated  TIMESTAMP WITH TIME ZONE NOT NULL
);
