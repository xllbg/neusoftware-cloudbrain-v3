package com.neuedu.cloudhospital.modules.prescription.service;

import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.api.*;
import com.neuedu.cloudhospital.shared.enums.*;
import static com.neuedu.cloudhospital.modules.prescription.service.RxFailure.require;

@Component
@Profile({"mysql","prod"})
public record RxAccess(ObjectProvider<EncounterApi> visits,
                       ObjectProvider<MedicalRecordQueryApi> records,
                       ObjectProvider<HealthProfileQueryApi> profiles,
                       ObjectProvider<ReceiptPort> receipts) {
    public static <T> T needed(ObjectProvider<T> provider) {
        var api=provider.getIfAvailable();
        require(api!=null,502,"联合服务尚未接入");
        return api;
    }
    public CurrentUserDTO doctor() {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        require(auth!=null && auth.isAuthenticated() && auth.getPrincipal() instanceof CurrentUserDTO,
                401,"需要有效的登录身份");
        var user=(CurrentUserDTO)auth.getPrincipal();
        require(user.role()==Role.DOCTOR && user.doctorId()!=null,403,"需要医生权限");
        return user;
    }
    public EncounterDTO read(long id) {
        var user=doctor();
        var visit=needed(visits).getEncounter(id);
        require(visit!=null && visit.encounterId()==id && user.doctorId().equals(visit.doctorId()),
                403,"非本次接诊医生");
        return visit;
    }
    public HealthProfileDTO profile(EncounterDTO visit) {
        var value=needed(profiles).getHealthProfile(visit.patientId());
        require(value!=null && visit.patientId().equals(value.patientId()),502,"健康资料缺失或归属不符");
        return value;
    }
    public <T> T locked(long id, Supplier<T> action) {
        var doctor=doctor();
        return needed(visits).withWriteLock(id, visit -> {
            require(visit!=null && visit.encounterId()==id && doctor.doctorId().equals(visit.doctorId()),
                    403,"非本次接诊医生");
            require(visit.status()==EncounterStatus.IN_PROGRESS && !needed(records).isArchived(id),
                    409,"就诊未接诊、已归档或已结束");
            return action.get();
        });
    }
}
