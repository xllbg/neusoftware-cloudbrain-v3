package com.neuedu.cloudhospital.modules.prescription.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.neuedu.cloudhospital.shared.dto.DrugDTO;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UsageReferenceTest {
    private final Map<String,RxAssistant.UsageReference> refs;
    private final DrugDTO drug=new DrugDTO(1L,"TW-DHA00202438009","演练","片剂","片");

    UsageReferenceTest() throws Exception {
        refs=new ObjectMapper().readValue(Path.of("../database/prescription/training/adult-usage.json").toFile(),
            new TypeReference<Map<String,RxAssistant.UsageReference>>(){});
    }

    @Test void singleUseNeverMultipliesByDays(){
        var row=refs.get(drug.drugCode()).resolve(drug,new RxAssistant.Decision(1,"a","b","1片",0,"口服",7,99));
        assertEquals("仅一次",row.frequency());
        assertEquals("本次发作",row.duration());
        assertEquals(1,row.quantity().intValue());
    }

    @Test void unsupportedDoseDoesNotClearOtherFields(){
        var row=refs.get(drug.drugCode()).resolve(drug,new RxAssistant.Decision(1,"a","b","99片",0,"口服",1,99));
        assertEquals("待医生核定",row.dosage());
        assertEquals("口服",row.route());
    }

    @Test void fixedTotalCalculatedByServer(){
        var ref=refs.get("TW-DHY00102214103");
        var row=ref.resolve(new DrugDTO(2L,"TW-DHY00102214103","演练","片剂","片"),
                new RxAssistant.Decision(2,"a","b","1 片",3,"口服",2,999));
        assertEquals(6,row.quantity().intValue());
    }
}
