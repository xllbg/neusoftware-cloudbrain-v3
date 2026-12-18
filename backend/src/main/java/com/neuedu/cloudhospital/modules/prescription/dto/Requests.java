package com.neuedu.cloudhospital.modules.prescription.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import com.neuedu.cloudhospital.shared.dto.PrescriptionItemDTO;

public final class Requests {
    private Requests() {}
    public record Diagnosis(@Positive long encounterId,@NotBlank @Size(max=64) String diagnosisCode,
        @NotBlank @Size(max=128) String diagnosisName,@AssertTrue boolean confirmed) {}
    public record Plan(@Positive long encounterId,@Positive long diagnosisId) {}
    public record Check(@Positive long encounterId,@Positive long diagnosisId,
        @NotEmpty List<@NotNull @Valid PrescriptionItemDTO> items) {}
    public record Edit(@Positive int version,@NotEmpty List<@NotNull @Valid PrescriptionItemDTO> items) {}
    public record Confirm(@Positive int version,@AssertTrue boolean confirmed) {}
}
