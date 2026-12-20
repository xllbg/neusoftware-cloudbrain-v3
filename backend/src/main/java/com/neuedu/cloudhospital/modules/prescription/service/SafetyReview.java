package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.*;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.vo.*;
import com.neuedu.cloudhospital.modules.prescription.vo.ReviewEvidence.Path;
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
    private LabelIndex labels;
    private ExternalLabels external;

    public void supplement(DiagnosisDTO dx, Set<String> terms){
        if(external!=null)external.cache(dx,terms,db);
    }

    @org.springframework.beans.factory.annotation.Autowired
    void configureLabels(@org.springframework.beans.factory.annotation.Value("${rx.training-rules:}") String path)
            throws java.io.IOException {
        if(!path.isBlank()){
            var rules=java.nio.file.Path.of(path);
            labels=new LabelIndex(rules);
            String file=System.getenv("RX_TFDA_INDEX");
            if(file!=null && !file.isBlank())external=new ExternalLabels(rules,java.nio.file.Path.of(file));
        }
    }

    public List<String> searchLabels(String keyword){
        return labels==null?List.of():labels.search(keyword);
    }

    public List<String> searchExternal(String keyword){
        return external==null?List.of():external.search(keyword,db);
    }

    public Map<String,String> labels(DiagnosisDTO dx){
        if(labels==null)return Map.of();
        var local=labels.lookup(dx.diagnosisCode(),dx.diagnosisName());
        if(external==null)return local;
        var combined=new LinkedHashMap<>(local);
        combined.putAll(external.evidence(dx,db));
        return combined;
    }

    public SafetyReview(RxMapper db) { this.db=db; }

    public SafetyResult review(DiagnosisDTO diagnosis, HealthProfileDTO profile, List<PrescriptionItemDTO> lines) {
        return explain(diagnosis,profile,lines).result();
    }

    public ReviewEvidence explain(DiagnosisDTO diagnosis, HealthProfileDTO profile, List<PrescriptionItemDTO> lines) {
        var graph=new Query(profile);
        for (var line:lines) {
            Drug drug=db.drug(line.drugId());
            if (drug==null || !drug.name().equals(line.drugName()) || !drug.unit().equals(line.unit())) {
                graph.add(UNKNOWN,"药品库不匹配","目录",String.valueOf(line.drugId()));
            } else graph.visit(diagnosis.diagnosisCode(),drug,labels(diagnosis));
        }
        if(lines.isEmpty()) graph.add(UNKNOWN,"处方为空","处方","明细");
        return graph.result();
    }

    public ReviewEvidence retrieve(String diagnosis,HealthProfileDTO profile,Drug drug) {
        return retrieve(diagnosis,profile,drug,Map.of());
    }

    public ReviewEvidence retrieve(String diagnosis,HealthProfileDTO profile,Drug drug,Map<String,String> proof) {
        var query=new Query(profile);
        query.visit(diagnosis,drug,proof);
        return query.result();
    }

    // Per-request traversal. Clinical context is never added to the shared knowledge tables.
    private final class Query {
        final List<Path> paths=new ArrayList<>();
        final Map<Long,List<Ingredient>> ingredients=new HashMap<>();
        final Map<String,List<String>> allergens=new LinkedHashMap<>();
        final List<Drug> existing=new ArrayList<>(), proposed=new ArrayList<>();

        Query(HealthProfileDTO profile) {
            if(profile.allergies()==null) add(UNKNOWN,"缺少过敏史","健康资料","过敏史");
            else for(String label:profile.allergies()) {
                if(label==null || label.isBlank()) {
                    add(UNKNOWN,"空白过敏记录","健康资料","过敏史");
                    continue;
                }
                var products=db.allergyProducts(label);
                if(products.size()==1) {
                    var drug=products.get(0);
                    for(var edge:edges(drug))
                        allergens.put(edge.substance(),List.of(drug.name(),edge.source()));
                } else if(products.isEmpty() && db.knownIngredient(label)) {
                    allergens.put(label,List.of(label,"健康资料"));
                } else add(UNKNOWN,"无法唯一关联过敏记录","健康资料","过敏史",label);
            }
            if(profile.currentMedications()==null) add(UNKNOWN,"缺少当前用药记录","健康资料","当前用药");
            else for(String value:profile.currentMedications()) {
                var hits=value==null?List.<Drug>of():db.exact(value);
                if(hits.size()==1) existing.add(hits.get(0));
                else add(UNKNOWN,"用药记录未唯一匹配","健康资料","当前用药");
            }
        }

        List<Ingredient> edges(Drug drug) {
            return ingredients.computeIfAbsent(drug.id(),db::ingredients);
        }

        void visit(String dx,Drug drug,Map<String,String> proof) {
            var indication=db.indication(dx,drug.id());
            if(indication==null && proof.containsKey(drug.drugCode()))
                indication=new Rule(PASS,"说明书适应证："+proof.get(drug.drugCode()));
            add(indication==null?UNKNOWN:indication.risk(),indication==null?"未覆盖该诊断":indication.reason(),
                drug.sourceVersion(),dx,drug.name());
            for(var edge:edges(drug)) {
                var from=allergens.get(edge.substance());
                if(from==null) {
                    add(PASS,"成分关系",edge.source(),drug.name(),edge.substance());
                } else if(from.get(0).equals(edge.substance())) {
                    add(BLOCK,"命中过敏成分",edge.source(),drug.name(),edge.substance(),"过敏史");
                } else {
                    // A shared ingredient is a review signal, not a conclusion about causality.
                    add(BLOCK,"与过敏记录中的药品含有相同成分，需核对",
                        (edge.source().equals(from.get(1)) ? edge.source() : edge.source()+" / "+from.get(1)),drug.name(),edge.substance(),from.get(0),"过敏史");
                }
            }
            for(var other:existing) pair(drug,other,"当前用药");
            for(var other:proposed) pair(drug,other,"同方药品");
            proposed.add(drug);
        }

        void pair(Drug a,Drug b,String kind) {
            if(a.id()==b.id()) {
                add(BLOCK,"重复用药",a.sourceVersion(),a.name(),kind,b.name());
                return;
            }
            if (a.drugCode().startsWith("TW-") && b.drugCode().startsWith("TW-")
                    && a.ingredient().equals(b.ingredient())) {
                add(WARNING,"同成分重复，需复核",a.sourceVersion()+" / "+b.sourceVersion(),a.name(),kind,b.name());
                return;
            }
            long first=Math.min(a.id(),b.id()), second=Math.max(a.id(),b.id());
            var rule=db.pair(first,second);
            add(rule==null?UNKNOWN:rule.risk(),rule==null?"缺少组合规则":rule.reason(),
                "rx_interaction #"+first+"/"+second,a.name(),kind,b.name());
        }

        void add(DrugRisk risk,String reason,String source,String... nodes) {
            paths.add(new Path(risk,List.of(nodes),reason,source));
        }

        ReviewEvidence result() {
            var priority=List.of(PASS,WARNING,UNKNOWN,BLOCK);
            paths.sort(Comparator.comparingInt(p->-priority.indexOf(p.risk())));
            return new ReviewEvidence(paths.isEmpty()?UNKNOWN:paths.get(0).risk(),List.copyOf(paths));
        }
    }
}
