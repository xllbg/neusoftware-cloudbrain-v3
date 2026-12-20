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
    private final Map<String,String> searchable=new LinkedHashMap<>();
    private final TrainingIndex directory;

    LabelIndex(Path rules) throws IOException {
        directory=new TrainingIndex(rules);
        var catalog=rules.resolveSibling("catalog.jsonl");
        if(!Files.isRegularFile(catalog))return;
        var json=new ObjectMapper();
        for(String line:Files.readAllLines(catalog)){
            var entry=json.readTree(line);
            String text=entry.path("label").asText().strip();
            searchable.put("TW-"+entry.get("code").asText(),String.join(" ",text,
                    entry.path("generic").asText(),entry.path("ingredient").asText(),
                    entry.path("trade").asText(),entry.path("english").asText()).toLowerCase(Locale.ROOT));
            String terms=text.replaceFirst("。$","").replaceFirst("^退烧、止痛[(]缓解([^()]+)[)](及暂时性消炎)?$","$1");
            if(!LIST.matcher(terms).matches() || terms.matches(".*(禁|不适用|不得|除外|慎用|仅限|伴有|引起|所致|预防|治疗|适用|用于).*"))continue;
            for(String term:terms.split("[、,，]"))
                entries.computeIfAbsent(key(term),k->new LinkedHashMap<>()).put("TW-"+entry.get("code").asText(),text);
        }
    }

    private static String key(String name){
        String value=name.strip().replace("疼痛","痛").replace("疼","痛");
        return switch(value){
            case "牙齿痛","齿痛" -> "牙痛";
            case "皮炎" -> "皮肤炎";
            case "银屑病","干癣" -> "牛皮癣";
            case "支气管哮喘" -> "支气管气喘";
            default -> value;
        };
    }

    List<String> search(String keyword){
        String text=keyword.strip().toLowerCase(Locale.ROOT);
        var hits=new LinkedHashSet<>(entries.getOrDefault(key(text),Map.of()).keySet());
        searchable.forEach((code,value)->{if(value.contains(text))hits.add(code);});
        return hits.stream().limit(30).toList();
    }

    Map<String,String> lookup(String code,String name){
        if(!directory.unmapped(code,name))return Map.of();
        return entries.getOrDefault(key(name),Map.of());
    }
}
