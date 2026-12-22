package com.neuedu.cloudhospital.modules.prescription.controller;

import com.neuedu.cloudhospital.common.result.*;
import com.neuedu.cloudhospital.modules.prescription.dto.Requests.*;
import com.neuedu.cloudhospital.modules.prescription.facade.RxQueries;
import com.neuedu.cloudhospital.modules.prescription.service.RxFailure;
import com.neuedu.cloudhospital.modules.prescription.service.impl.*;
import com.neuedu.cloudhospital.shared.dto.ClinicalInfoDTO;
import com.neuedu.cloudhospital.shared.enums.PrescriptionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile({"mysql","prod"})
@RequestMapping("/api/v1/prescriptions")
public class PrescriptionController {
    private final RxQueries queries;
    private final RxWorkflow workflow;
    private final RxAssistant assistant;

    public PrescriptionController(RxQueries queries,RxWorkflow workflow,RxAssistant assistant) {
        this.queries=queries;
        this.workflow=workflow;
        this.assistant=assistant;
    }

    private <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0,"操作成功",data,UUID.randomUUID().toString());
    }
    private <T> ApiResponse<PageResult<T>> page(List<T> rows,int num,int size) {
        long first=(long)(num-1)*size;
        return ok(new PageResult<>(rows.stream().skip(first).limit(size).toList(),rows.size(),num,size));
    }
    @ExceptionHandler(RxFailure.class)
    ResponseEntity<ApiResponse<Void>> failure(RxFailure e) {
        int code=switch(e.status) {
            case 401,403 -> 20000+e.status-400;
            case 502,504 -> 60000+e.status-500;
            case 400 -> 10001;
            default -> 10000+e.status-400;
        };
        return ResponseEntity.status(e.status).body(new ApiResponse<>(code,e.getMessage(),null,UUID.randomUUID().toString()));
    }
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
        org.springframework.web.method.annotation.HandlerMethodValidationException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class,
        org.springframework.web.bind.ServletRequestBindingException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse<Void>> invalid(Exception e) {
        return failure(new RxFailure(400,"请核对请求字段和版本"));
    }

    @PostMapping("/diagnosis-suggestions")
    ApiResponse<?> suggest(@Valid @RequestBody ClinicalInfoDTO body) { return ok(assistant.suggest(body)); }

    @PostMapping("/diagnoses")
    ApiResponse<?> diagnose(@Valid @RequestBody Diagnosis body,@RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(workflow.diagnose(body,key));
    }

    @GetMapping("/diagnoses")
    ApiResponse<?> diagnoses(@RequestParam @Positive long encounterId,
            @RequestParam(defaultValue="1") @Positive int pageNum,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        return page(queries.listConfirmedDiagnoses(encounterId),pageNum,pageSize);
    }

    @GetMapping("/drugs")
    ApiResponse<?> drugs(@RequestParam @NotBlank String keyword) { return ok(assistant.searchDrugKnowledge(keyword)); }

    @PostMapping("/ai-recommendations")
    ApiResponse<?> rank(@Valid @RequestBody RxAssistant.CaseInput body) {
        return ok(assistant.rank(body));
    }

    record Manual(@Positive long encounterId,@Positive long diagnosisId,@NotEmpty List<@Positive Long> drugIds) {}
    @PostMapping("/manual-drafts")
    ApiResponse<?> manual(@Valid @RequestBody Manual body,@RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(assistant.manual(new Plan(body.encounterId(),body.diagnosisId()),body.drugIds(),key));
    }

    @PostMapping("/ai-plan")
    ApiResponse<?> compose(@Valid @RequestBody RxAssistant.CaseInput body,
            @RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(assistant.compose(body,key));
    }

    record Recompose(@Positive int version,@Valid @NotNull RxAssistant.CaseInput input) {}
    @PostMapping("/{id}/ai-plan")
    ApiResponse<?> recompose(@PathVariable @Positive long id,@Valid @RequestBody Recompose body,
            @RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(assistant.recompose(body.input(),key,id,body.version()));
    }

    @PostMapping("/drug-recommendations")
    ApiResponse<?> recommend(@Valid @RequestBody Plan body) { return ok(assistant.recommend(body)); }

    @PostMapping("/safety-checks")
    ApiResponse<?> check(@Valid @RequestBody Check body) { return ok(workflow.check(body)); }

    record AiReviewRequest(@Positive int version,@NotNull @Valid ClinicalInfoDTO clinical) {}
    @PostMapping("/{id}/ai-review")
    ApiResponse<?> aiReview(@PathVariable @Positive long id,@Valid @RequestBody AiReviewRequest body) {
        return ok(assistant.aiReview(id,body.version(),body.clinical()));
    }

    @PostMapping("/drafts")
    ApiResponse<?> draft(@Valid @RequestBody Plan body,@RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(assistant.draft(body,key));
    }

    @PutMapping("/{id}")
    ApiResponse<?> edit(@PathVariable @Positive long id,@Valid @RequestBody Edit body) {
        return ok(workflow.edit(id,body));
    }

    @GetMapping("/{id}")
    ApiResponse<?> detail(@PathVariable @Positive long id) { return ok(queries.detail(id)); }

    @PostMapping("/{id}/confirm")
    ApiResponse<?> confirm(@PathVariable @Positive long id,@Valid @RequestBody Confirm body,
                           @RequestHeader("Idempotency-Key") @NotBlank String key) {
        return ok(assistant.save(id,body,key));
    }

    @GetMapping("/{id}/evidence")
    ApiResponse<?> evidence(@PathVariable @Positive long id,@RequestParam @Positive int version) {
        return ok(workflow.evidence(id,version));
    }

    @GetMapping("/{id}/revisions")
    ApiResponse<?> revisions(@PathVariable @Positive long id) {
        return ok(workflow.history(id));
    }

    @GetMapping
    ApiResponse<?> list(@RequestParam @Positive long encounterId,@RequestParam(required=false) PrescriptionStatus status,
            @RequestParam(defaultValue="1") @Positive int pageNum,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        return page(queries.list(encounterId,status),pageNum,pageSize);
    }
}
