package com.neuedu.cloudhospital.modules.prescription.vo;

import java.util.List;
import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;

public record SafetyResult(DrugRisk risk, List<String> findings) {
    public SafetyResult { findings = List.copyOf(findings); }
}
