CREATE TABLE IF NOT EXISTS rx_diagnosis_alias (
  diagnosis_id BIGINT NOT NULL PRIMARY KEY,
  alias_name VARCHAR(128) NOT NULL,
  FOREIGN KEY (diagnosis_id) REFERENCES rx_diagnosis(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
