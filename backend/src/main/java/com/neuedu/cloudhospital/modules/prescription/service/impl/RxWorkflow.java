package com.neuedu.cloudhospital.modules.prescription.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.cloudhospital.modules.prescription.vo.ReviewEvidence;
import com.neuedu.cloudhospital.modules.prescription.vo.ReviewEvidence.Revision;
import com.neuedu.cloudhospital.modules.prescription.dto.Requests.*;
import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.Key;
import com.neuedu.cloudhospital.modules.prescription.facade.RxQueries;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.service.*;
import com.neuedu.cloudhospital.modules.prescription.vo.SafetyResult;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.enums.*;
import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import static com.neuedu.cloudhospital.modules.prescription.service.RxFailure.require;

@Service
@Profile({"mysql","prod"})
public class RxWorkflow {
    private final RxMapper db;
    private final RxAccess access;
    private final RxQueries queries;
    private final SafetyReview review;
    private final ObjectMapper json;

    public RxWorkflow(RxMapper db,RxAccess access,RxQueries queries,SafetyReview review,ObjectMapper json) {
        this.db=db;
        this.access=access;
        this.queries=queries;
        this.review=review;
        this.json=json;
    }

    public DiagnosisDTO diagnosis(long visit,long dx) {
        access.read(visit);
        var diagnosis=db.diagnosis(dx,visit);
        require(diagnosis!=null,422,"请先确认本次就诊的诊断");
        return diagnosis;
    }
    public SafetyResult check(Check req) {
        var visit=access.read(req.encounterId());
        var dx=diagnosis(req.encounterId(),req.diagnosisId());
        return review.review(dx,access.profile(visit),req.items());
    }

    private <T> T once(String op,String key,Object req,Class<T> type,Supplier<T> write) {
        require(key!=null && !key.isBlank(),400,"缺少幂等键");
        return RxAccess.needed(access.receipts()).once(access.doctor().userId(),op,key,req,type,write);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public DiagnosisDTO diagnose(Diagnosis req,String key) {
        require(req.confirmed(),422,"医生尚未确认");
        access.read(req.encounterId());
        return once("confirmDiagnosis",key,req,DiagnosisDTO.class,()->access.locked(req.encounterId(),()->{
            var id=new Key();
            db.insertDiagnosis(id,req.encounterId(),access.doctor().doctorId(),req.diagnosisCode(),req.diagnosisName());
            return db.diagnosis(id.id,req.encounterId());
        }));
    }

    // A proposal has already been produced outside the encounter lock.
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PrescriptionDTO draft(Plan plan,List<PrescriptionItemDTO> proposal,String key) {
        return createDraft(plan,proposal,key,"draftPrescription",plan);
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PrescriptionDTO manualDraft(Plan plan,List<PrescriptionItemDTO> proposal,String key) {
        return createDraft(plan,proposal,key,"manualDraft",List.of(plan,proposal));
    }
    private PrescriptionDTO createDraft(Plan plan,List<PrescriptionItemDTO> proposal,String key,String op,Object request) {
        long visit=plan.encounterId();
        access.read(visit);
        return once(op,key,request,PrescriptionDTO.class,()->access.locked(visit,()->{
            diagnosis(visit,plan.diagnosisId());
            var id=new Key();
            db.draft(id,visit,access.doctor().doctorId(),plan.diagnosisId());
            return writeItems(id.id,proposal);
        }));
    }

    private PrescriptionDTO writeItems(long id,List<PrescriptionItemDTO> items) {
        require(!items.isEmpty(),422,"缺少药品");
        var seen=new HashSet<Long>();
        for (var item:items) {
            var drug=db.drug(item.drugId());
            require(drug!=null && seen.add(item.drugId()) && drug.name().equals(item.drugName())
                && drug.unit().equals(item.unit()),422,"药品编号、名称、单位不符或重复");
            db.add(id,item);
        }
        var saved=queries.detail(id);
        append(saved.version()==1?"生成草稿":"医生修改",saved,evidenceFor(saved));
        return saved;
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PrescriptionDTO edit(long id,Edit req) {
        var rx=queries.detail(id);
        return access.locked(rx.encounterId(),()->{
            require(db.bump(id,req.version())==1,409,"草稿已变更，请刷新");
            db.removeItems(id);
            return writeItems(id,req.items());
        });
    }

    private void append(String action,PrescriptionDTO rx,ReviewEvidence evidence) {
        var snapshot=new Revision(action,rx,evidence);
        db.append(rx.prescriptionId(),rx.version(),json.valueToTree(snapshot).toString());
    }

    private ReviewEvidence evidenceFor(PrescriptionDTO rx) {
        var dx=diagnosis(rx.encounterId(),rx.diagnosisId());
        var profile=access.profile(access.read(rx.encounterId()));
        return review.explain(dx,profile,rx.items());
    }

    @Transactional(readOnly=true)
    public ReviewEvidence evidence(long id,int version) {
        var rx=queries.detail(id);
        require(rx.version()==version,409,"处方已变更，请刷新");
        return evidenceFor(rx);
    }

    @Transactional(readOnly=true)
    public List<Revision> history(long id) {
        queries.detail(id);
        return db.revisions(id).stream().map(row->{
            try { return json.readValue(row,Revision.class); }
            catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new IllegalStateException("无法读取处方版本",ex);
            }
        }).toList();
    }

    public void verifyAccess(long id) { queries.detail(id); }

    private void requireComplete(PrescriptionDTO rx) {
        for (var item : rx.items()) {
            require(java.util.stream.Stream.of(item.dosage(),item.frequency(),item.route(),item.duration())
                    .noneMatch(value -> value == null || value.isBlank() || value.contains("待医生核定")),
                    422,"请先核定药品用法和用量，再确认处方");
        }
    }

    public void requireDraft(long id,int version) {
        var rx=queries.detail(id);
        require(rx.status()==PrescriptionStatus.DRAFT && rx.version()==version,409,"草稿已变化");
        requireComplete(rx);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PrescriptionDTO confirm(long id,Confirm req,String key) {
        require(req.confirmed(),422,"医生尚未确认");
        long visit=queries.detail(id).encounterId();
        return once("confirmPrescription",key,List.of(id,req),PrescriptionDTO.class,()->access.locked(visit,()->{
            var rx=queries.detail(id);
            require(rx.status()==PrescriptionStatus.DRAFT && rx.version()==req.version(),409,"草稿已变化");
            requireComplete(rx);
            var evidence=evidenceFor(rx);
            require("AI_PASS".equals(db.latestAuditRisk(id,req.version())),422,"请先对当前版本检查用药风险");
            try {
                var recorded=json.readTree(db.latestAuditFindings(id,req.version()));
                var currentProfile=access.profile(access.read(rx.encounterId()));
                require(recorded.path("profile").equals(json.valueToTree(currentProfile)),409,"患者健康资料已变化，请重新检查用药风险");
            } catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException ex) {
                throw new RxFailure(422,"审核记录无效，请重新检查用药风险");
            }
            var time=LocalDateTime.now(ZoneId.of("Asia/Shanghai")).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
            require(db.confirm(id,req.version(),time)==1,409,"草稿已变更");
            db.audit(id,req.version(),"CONFIRMED",json.valueToTree(List.of()).toString());
            var saved=queries.detail(id);
            append("医生确认",saved,evidence);
            return saved;
        }));
    }
}
