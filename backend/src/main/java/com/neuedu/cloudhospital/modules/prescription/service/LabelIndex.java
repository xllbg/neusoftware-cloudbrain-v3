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

    record Product(String code,String name,String spec,String unit,String ingredient,String source,
                   java.time.LocalDate expiry,String label) {}
    final Map<String,Product> products=new LinkedHashMap<>();

    LabelIndex(Path rules) throws IOException {
        this(rules,null);
    }

    LabelIndex(Path rules,Path external) throws IOException {
        directory=new TrainingIndex(rules);
        var catalog=external==null?rules.resolveSibling("catalog.jsonl"):external;
        if(!Files.isRegularFile(catalog))return;
        var json=new ObjectMapper();
        for(String line:Files.readAllLines(catalog)){
            var entry=json.readTree(line);
            String text=entry.path("label").asText().strip();
            searchable.put("TW-"+entry.get("code").asText(),String.join(" ",text,
                    entry.path("generic").asText(),entry.path("ingredient").asText(),
                    entry.path("trade").asText(),entry.path("english").asText()).toLowerCase(Locale.ROOT));
            if(external!=null){
                String code=entry.path("code").asText(), generic=entry.path("generic").asText();
                String form=entry.path("form").asText(), trade=entry.path("trade").asText();
                String license=entry.path("license").asText(), ingredient=entry.path("ingredient").asText();
                var expiry=java.time.LocalDate.parse(entry.path("validThrough").asText().replace('/','-'));
                String name=generic+"·"+trade;
                int capacity=Math.max(1,126-form.length()-3);
                String spec=form+" · "+ingredient.substring(0,Math.min(ingredient.length(),capacity));
                if(!code.matches("[A-Z0-9]{1,60}") || license.isBlank() || license.length()>59 ||
                        generic.isBlank() || ingredient.isBlank() || entry.path("ingredientCode").asText().isBlank() ||
                        trade.isBlank() || name.length()>128 || spec.length()>128 ||
                        !form.matches(".*(锭|胶囊|乳膏|软膏|眼液|鼻喷|糖浆|颗粒|悬液|吸入).*"))continue;
                String unit=form.contains("膏")?"支":form.matches(".*(液|浆|喷|吸入).*")?"瓶":form.contains("颗粒")?"袋":
                        form.contains("胶囊")?"粒":"片";
                String id="TW-"+code;
                if(products.putIfAbsent(id,new Product(id,name,spec,unit,generic,"TFDA "+license,expiry,text))!=null)
                    throw new IOException("Duplicate TFDA code");
            }
            // Curated labels remain strict. The wider snapshot indexes individual
            // indication phrases and keeps the full label as qualification context.
            String terms=external==null?text.replaceFirst("。$","")
                    .replaceFirst("^退烧、止痛[(]缓解([^()]+)[)](及暂时性消炎)?$","$1"):text;
            if(external==null && !LIST.matcher(terms).matches())continue;
            if(external==null && terms.matches(".*(禁|不适用|不得|除外|慎用|仅限|伴有|引起|所致|预防|治疗|适用|用于).*"))continue;
            for(String term:terms.split("[。；;、,，()（）]")){
                String normalized=term.strip();
                if(normalized.length()>=2)
                    entries.computeIfAbsent(key(normalized),k->new LinkedHashMap<>()).put("TW-"+entry.get("code").asText(),text);
            }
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
        var hits=new LinkedHashMap<>(entries.getOrDefault(key(name),Map.of()));
        if(hits.isEmpty()){
            var words=List.of(name,name.replaceFirst("^(急性|慢性|原发性|继发性)", ""));
            for(var product:products.values()){
                if(words.stream().anyMatch(word->word.length()>=3 && product.label().contains(word))){
                    hits.put(product.code(),product.label());
                }
            }
        }
        return hits;
    }
}
