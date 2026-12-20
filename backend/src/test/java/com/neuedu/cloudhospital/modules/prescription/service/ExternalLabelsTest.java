package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.Drug;
import com.neuedu.cloudhospital.shared.dto.DiagnosisDTO;
import java.nio.file.*;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ExternalLabelsTest {
    @Test void requiresCurrentExactEvidence(@TempDir Path dir) throws Exception {
        var rules=Files.createFile(dir.resolve("rules.txt"));
        var file=dir.resolve("external.jsonl");
        var source=new ExternalLabels(rules,file);
        var dx=new DiagnosisDTO(1L,2L,"ZTEST","演练疾病",null);
        var writes=new ArrayList<List<Object>>();
        var available=new AtomicBoolean();
        var db=(RxMapper)Proxy.newProxyInstance(RxMapper.class.getClassLoader(),new Class<?>[]{RxMapper.class},
                (object,method,args)->{
                    if(method.getName().equals("cacheProduct")){
                        writes.add(List.of(args));return null;
                    }
                    if(method.getName().equals("byCodes"))return available.get()?List.of(
                            new Drug(3,"TW-ABC","甲·乙","锭剂 · A","片","甲","TFDA 许可")):List.of();
                    return null;
                });
        source.cache(dx,Set.of(),db);
        assertTrue(writes.isEmpty());
        Files.writeString(file,"""
            {"code":"ABC","generic":"甲","ingredient":"A","ingredientCode":"100","license":"许可","form":"锭剂","trade":"乙","label":"感冒、演练疾病所伴随之咳嗽","validThrough":"2099/01/01"}
            """);
        source.cache(dx,Set.of("甲"),db);
        assertEquals(1,writes.size());
        assertEquals(List.of("TW-ABC","甲·乙","锭剂 · A","片","甲","TFDA 许可"),writes.get(0));
        writes.clear();
        source.search("甲",db);
        assertEquals(List.of(List.of("TW-ABC","甲·乙","锭剂 · A","片","甲","TFDA 许可")),writes);
        assertTrue(source.evidence(dx,db).isEmpty());
        available.set(true);
        assertEquals("感冒、演练疾病所伴随之咳嗽",source.evidence(dx,db).get("TW-ABC"));
        assertTrue(source.evidence(new DiagnosisDTO(1L,2L,"Z","疾病",null),db).isEmpty());
        Files.setLastModifiedTime(file,java.nio.file.attribute.FileTime.fromMillis(0));
        assertTrue(source.evidence(dx,db).isEmpty());
    }
}
