package com.neuedu.cloudhospital.modules.prescription.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/** Preview only. Match complete indication terms, never a substring of a qualified disease. */
final class LabelIndex {
    private static final Pattern LIST=Pattern.compile("[一-龥]{2,20}(?:[、,，][一-龥]{2,20})*");
    private final Map<String,Map<String,String>> entries=new HashMap<>();
    private final TrainingIndex directory;

    LabelIndex(Path rules) throws IOException {
        directory=new TrainingIndex(rules);
        var catalog=rules.resolveSibling("catalog.jsonl");
        if(!Files.isRegularFile(catalog))return;
        var json=new ObjectMapper();
        for(String line:Files.readAllLines(catalog)){
            var entry=json.readTree(line);
            String text=entry.path("label").asText().strip();
            String terms=text.replaceFirst("。$","").replaceFirst("^退烧、止痛[(]缓解([^()]+)[)](及暂时性消炎)?$","$1");
            if(!LIST.matcher(terms).matches() || terms.matches(".*(禁|不适用|不得|除外|慎用|仅限|伴有|引起|所致|预防|治疗|适用|用于).*"))continue;
            for(String term:terms.split("[、,，]"))
                entries.computeIfAbsent(key(term),k->new LinkedHashMap<>()).put("TW-"+entry.get("code").asText(),text);
        }
    }

    private static String key(String name){
        return name.strip().replace("疼痛","痛").replace("疼","痛");
    }

    Map<String,String> lookup(String code,String name){
        if(!directory.unmapped(code,name))return Map.of();
        return entries.getOrDefault(key(name),Map.of());
    }
}
