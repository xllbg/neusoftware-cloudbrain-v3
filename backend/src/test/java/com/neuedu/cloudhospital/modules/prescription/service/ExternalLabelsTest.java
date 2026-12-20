package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.Drug;
import com.neuedu.cloudhospital.shared.dto.DiagnosisDTO;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExternalLabelsTest {
    @Test void requiresCurrentExactEvidence(@TempDir Path dir) throws Exception {
        var rules=Files.createFile(dir.resolve("rules.txt"));
        var file=dir.resolve("external.jsonl");
        var source=new ExternalLabels(rules,file);
        var dx=new DiagnosisDTO(1L,2L,"ZTEST","演练疾病",null);
        var db=mock(RxMapper.class);
        source.cache(dx,Set.of(),db);
        verifyNoInteractions(db);
        Files.writeString(file,"""
            {"code":"ABC","generic":"甲","ingredient":"A","ingredientCode":"100","license":"许可","form":"锭剂","trade":"乙","label":"演练疾病","validThrough":"2099/01/01"}
            """);
        source.cache(dx,Set.of("甲"),db);
        verify(db).cacheProduct("TW-ABC","甲·乙","锭剂 · A","片","甲","TFDA 许可");
        assertTrue(source.evidence(dx,db).isEmpty());
        when(db.byCodes(List.of("TW-ABC"))).thenReturn(List.of(new Drug(3,"TW-ABC","甲·乙","锭剂 · A","片","甲","TFDA 许可")));
        assertEquals("演练疾病",source.evidence(dx,db).get("TW-ABC"));
        assertTrue(source.evidence(new DiagnosisDTO(1L,2L,"Z","疾病",null),db).isEmpty());
        Files.setLastModifiedTime(file,java.nio.file.attribute.FileTime.fromMillis(0));
        assertTrue(source.evidence(dx,db).isEmpty());
    }
}
