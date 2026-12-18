package com.neuedu.cloudhospital.modules.prescription.vo;

import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;
import com.neuedu.cloudhospital.shared.dto.PrescriptionDTO;
import java.util.List;

public record ReviewEvidence(DrugRisk risk, List<Path> paths) {
    public record Path(DrugRisk risk, List<String> nodes, String reason, String source) {}
    public record Revision(String action, PrescriptionDTO prescription, ReviewEvidence evidence) {}

    public SafetyResult result() {
        return new SafetyResult(risk,paths.stream().filter(p->p.risk()!=DrugRisk.PASS)
                .map(p->String.join(" → ",p.nodes())+"："+p.reason()).distinct().toList());
    }
}
