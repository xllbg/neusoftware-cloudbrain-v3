-- Apply once to cloud_hospital. Cross-module IDs are logical references.
CREATE TABLE rx_diagnosis (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  encounter_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  diagnosis_code VARCHAR(64) NOT NULL,
  diagnosis_name VARCHAR(128) NOT NULL,
  status VARCHAR(32) NOT NULL,
  KEY ix_dx_visit (encounter_id, status),
  UNIQUE (id, encounter_id, doctor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_drug (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  drug_code VARCHAR(64) NOT NULL UNIQUE,
  name VARCHAR(128) NOT NULL,
  specification VARCHAR(128) NOT NULL,
  unit VARCHAR(32) NOT NULL,
  ingredient VARCHAR(128) NOT NULL,
  source_version VARCHAR(64) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_interaction (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  drug_a_id BIGINT NOT NULL,
  drug_b_id BIGINT NOT NULL,
  risk VARCHAR(32) NOT NULL,
  reason TEXT NOT NULL,
  UNIQUE (drug_a_id, drug_b_id),
  FOREIGN KEY (drug_a_id) REFERENCES rx_drug(id),
  FOREIGN KEY (drug_b_id) REFERENCES rx_drug(id),
  CHECK (drug_a_id < drug_b_id),
  CHECK (risk IN ('PASS','WARNING','BLOCK','UNKNOWN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_indication (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  diagnosis_code VARCHAR(64) NOT NULL,
  drug_id BIGINT NOT NULL,
  allowed BOOLEAN NOT NULL,
  reason TEXT NOT NULL,
  UNIQUE (diagnosis_code,drug_id),
  FOREIGN KEY (drug_id) REFERENCES rx_drug(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_prescription (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  encounter_id BIGINT NOT NULL,
  diagnosis_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
  version INT NOT NULL DEFAULT 1,
  confirmed_at DATETIME(3) NULL,
  KEY ix_rx_visit (encounter_id,status),
  FOREIGN KEY (diagnosis_id,encounter_id,doctor_id) REFERENCES rx_diagnosis(id,encounter_id,doctor_id),
  CHECK (version >= 1),
  CHECK ((status='DRAFT' AND confirmed_at IS NULL) OR (status='CONFIRMED' AND confirmed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_item (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  prescription_id BIGINT NOT NULL,
  drug_id BIGINT NOT NULL,
  drug_name VARCHAR(128) NOT NULL,
  dosage VARCHAR(128) NOT NULL,
  frequency VARCHAR(128) NOT NULL,
  route VARCHAR(128) NOT NULL,
  duration VARCHAR(128) NOT NULL,
  quantity DECIMAL(12,3) NOT NULL,
  unit VARCHAR(32) NOT NULL,
  FOREIGN KEY (prescription_id) REFERENCES rx_prescription(id),
  FOREIGN KEY (drug_id) REFERENCES rx_drug(id),
  UNIQUE (prescription_id,drug_id),
  CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rx_safety_check (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  prescription_id BIGINT NOT NULL,
  version INT NOT NULL,
  risk VARCHAR(32) NOT NULL,
  findings JSON NOT NULL,
  FOREIGN KEY (prescription_id) REFERENCES rx_prescription(id),
  KEY ix_rx_checks (prescription_id,version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
