package com.neuedu.cloudhospital.modules.prescription.facade;

import java.time.ZoneId;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.Header;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.service.RxAccess;
import com.neuedu.cloudhospital.shared.api.*;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.enums.PrescriptionStatus;
import static com.neuedu.cloudhospital.modules.prescription.service.RxFailure.require;

@Service
@Profile({"mysql","prod"})
@Transactional(readOnly=true)
public class RxQueries implements DiagnosisQueryApi, PrescriptionQueryApi {
    private final RxMapper db;
    private final RxAccess access;
    public RxQueries(RxMapper db,RxAccess access) {
        this.db=db;
        this.access=access;
    }

    public List<DiagnosisDTO> listConfirmedDiagnoses(Long id) {
        access.read(id);
        return db.diagnoses(id);
    }
    public boolean hasDrafts(Long id) {
        access.read(id);
        return db.drafts(id);
    }
    public List<PrescriptionDTO> listConfirmedPrescriptions(Long id) {
        return list(id,PrescriptionStatus.CONFIRMED);
    }
    public List<PrescriptionDTO> list(Long id, PrescriptionStatus filter) {
        access.read(id);
        return db.headers(id).stream().filter(h->filter==null || h.status()==filter).map(this::convert).toList();
    }
    public PrescriptionDTO detail(long id) {
        var h=db.header(id);
        require(h!=null,404,"未找到处方");
        access.read(h.encounterId());
        return convert(h);
    }
    private PrescriptionDTO convert(Header h) {
        return new PrescriptionDTO(h.id(),h.encounterId(),h.doctorId(),h.diagnosisId(),h.status(),
            db.items(h.id()),h.version(),h.confirmedAt()==null?null:
                h.confirmedAt().atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime());
    }
}
