package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.*;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.vo.SafetyResult;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;
import static com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk.*;

@Component
@Profile({"mysql","prod"})
public class SafetyReview {
    private final RxMapper db;
    public SafetyReview(RxMapper db) { this.db=db; }

    // Only explicit, structured training labels are covered. Never infer "none" from missing data.
    public SafetyResult review(String diagnosis, HealthProfileDTO profile, List<PrescriptionItemDTO> lines) {
        var drugs = new ArrayList<Drug>();
        for (var line:lines) {
            Drug drug=db.drug(line.drugId());
            if (drug==null || !drug.name().equals(line.drugName()) || !drug.unit().equals(line.unit()))
                return new SafetyResult(UNKNOWN,List.of("药品库中无法核实条目 "+line.drugId()));
            drugs.add(drug);
        }
        return assess(diagnosis,profile,drugs);
    }

    public SafetyResult screen(String diagnosis,HealthProfileDTO profile,Drug drug) {
        return assess(diagnosis,profile,List.of(drug));
    }

    private SafetyResult assess(String diagnosis,HealthProfileDTO profile,List<Drug> drugs) {
        var issues = new Findings();
        var known = new ArrayList<Drug>();
        var allergies = profile.allergies();
        var current = profile.currentMedications();
        if (allergies == null) issues.add(UNKNOWN,"缺少过敏史");
        if (current == null) issues.add(UNKNOWN,"缺少当前用药记录");
        if (drugs.isEmpty()) issues.add(UNKNOWN,"处方为空");
        for (Drug drug:drugs) {
            var rule=db.indication(diagnosis,drug.id());
            issues.rule(rule,drug.name()+" → "+diagnosis);
            if (allergies!=null) for (String allergy:allergies) {
                if (matches(drug,allergy))
                    issues.add(BLOCK,drug.name()+" → "+drug.ingredient()+"，命中过敏记录 "+allergy+"（"+drug.sourceVersion()+"）");
                else if (allergy==null || allergy.isBlank() || !db.knownAllergen(allergy))
                    issues.add(UNKNOWN,"过敏记录未被教学库覆盖");
            }
            for (Drug other:known) checkPair(issues,drug,other);
            if (current!=null) for (String value:current) {
                var matches=value==null ? List.<Drug>of() : db.exact(value);
                if (matches.size()!=1) issues.add(UNKNOWN,"当前用药未唯一匹配教学库");
                else checkPair(issues,drug,matches.get(0));
            }
            known.add(drug);
        }
        return issues.result();
    }

    private boolean matches(Drug d,String s) {
        return d.name().equals(s)||d.ingredient().equals(s)||d.drugCode().equals(s);
    }

    private void checkPair(Findings issues, Drug a, Drug b) {
        if (a.id()==b.id()) { issues.add(BLOCK,"重复用药："+a.name()); return; }
        var rule=db.pair(Math.min(a.id(),b.id()),Math.max(a.id(),b.id()));
        issues.rule(rule,a.name()+" ↔ "+b.name());
    }

    private static final class Findings {
        final List<DrugRisk> priority=List.of(PASS,WARNING,UNKNOWN,BLOCK);
        final Set<String> notes=new LinkedHashSet<>();
        DrugRisk risk=PASS;
        void rule(Rule rule,String label) {
            if (rule==null) add(UNKNOWN,label+"：缺少规则");
            else if (rule.risk()!=PASS) add(rule.risk(),label+"："+rule.reason());
        }
        void add(DrugRisk value,String text) {
            if (priority.indexOf(value)>priority.indexOf(risk)) risk=value;
            notes.add(text);
        }
        SafetyResult result() { return new SafetyResult(risk,List.copyOf(notes)); }
    }
}
