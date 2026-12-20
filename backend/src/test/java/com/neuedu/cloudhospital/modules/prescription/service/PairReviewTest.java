package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.*;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.enums.DiagnosisStatus;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PairReviewTest {
    @Test void missingRuleIsUnknownEvenWhenBothDrugsPassIndividually(){
        var db=mock(RxMapper.class);
        var review=new SafetyReview(db);
        var dx=new DiagnosisDTO(1L,2L,"D","虚构诊断",DiagnosisStatus.CONFIRMED);
        var profile=new HealthProfileDTO(3L,"",List.of(),List.of());
        var lines=List.of(1L,2L).stream().map(id->{
            var d=new Drug(id,"D"+id,"演练"+id,"","片","成分"+id,"演练");
            when(db.drug(id)).thenReturn(d);
            when(db.indication("D",id)).thenReturn(new Rule(PASS,"演练"));
            return new PrescriptionItemDTO(id,d.name(),"演练","演练","演练","演练",BigDecimal.ONE,"片");
        }).toList();
        assertEquals(PASS,review.review(dx,profile,lines.subList(0,1)).risk());
        var result=review.review(dx,profile,lines);
        assertEquals(UNKNOWN,result.risk());
        assertTrue(result.findings().get(0).contains("缺少组合规则"));
        when(db.pair(1,2)).thenReturn(new Rule(BLOCK,"冲突"));
        assertEquals(BLOCK,review.review(dx,profile,lines).risk());
    }
}
