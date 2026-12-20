package com.neuedu.cloudhospital.modules.prescription.service;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LabelIndexTest {
    private final Path rules=Path.of("../database/prescription/training/rules.txt");

    @Test void labelOnlyAndSpellingVariant() throws Exception {
        var index=new LabelIndex(rules);
        var hits=index.lookup("K08.8","牙痛");
        assertEquals(2,hits.size());
        assertEquals(hits,index.lookup("K08.8","牙疼"));
        assertTrue(hits.values().stream().allMatch(s->s.contains("牙痛")));
    }

    @Test void supplementaryAndAliases() throws Exception {
        var index=new LabelIndex(rules);
        assertTrue(index.search("CINNARIZINE").contains("TW-DHA00202462908"));
        assertTrue(index.lookup("R42","眩晕").containsKey("TW-DHA00202462908"));
        assertTrue(index.search("牙齿疼痛").containsAll(index.lookup("K08.8","牙痛").keySet()));
        assertTrue(index.lookup("K08.8","牙齿疼痛").size()>=2);
    }

    @Test void noPartialMatchOrOverride() throws Exception {
        var index=new LabelIndex(rules);
        assertTrue(index.lookup("R53","乏力").isEmpty());
        assertTrue(index.lookup("R51","牙痛").isEmpty());
        assertTrue(index.lookup("K08.8","头痛").isEmpty());
        assertTrue(index.lookup("K08.8","痛").isEmpty());
        assertTrue(index.lookup("K08.8","否认牙痛").isEmpty());
    }
}
