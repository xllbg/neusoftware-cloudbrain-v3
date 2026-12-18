package com.neuedu.cloudhospital.modules.prescription.entity;

import java.time.LocalDateTime;
import com.neuedu.cloudhospital.shared.dto.DrugDTO;
import com.neuedu.cloudhospital.shared.enums.*;
import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;

public final class RxRows {
    private RxRows() {}
    public record Drug(long id, String drugCode, String name, String specification, String unit,
                       String ingredient, String sourceVersion) {
        public DrugDTO dto() { return new DrugDTO(id, drugCode, name, specification, unit); }
    }
    public record Ingredient(String substance,String source) {}
    public record Rule(DrugRisk risk, String reason) {}
    public record Header(Long id, Long encounterId, Long doctorId, Long diagnosisId,
                         PrescriptionStatus status, int version, LocalDateTime confirmedAt) {}
    public static class Key {
        public Long id;
    }
}
