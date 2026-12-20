package com.neuedu.cloudhospital.modules.prescription.service;

import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.shared.dto.DiagnosisDTO;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Independent TFDA snapshot. Only promotion writes records. Review is read-only. */
final class ExternalLabels {
    private final Path rules, file;
    private LabelIndex index;
    private long version=-1;

    ExternalLabels(Path rules,Path file){
        this.rules=rules;
        this.file=file;
    }

    private synchronized LabelIndex current(){
        try {
            long stamp=Files.getLastModifiedTime(file).toMillis();
            if(stamp<System.currentTimeMillis()-Duration.ofDays(14).toMillis())return null;
            if(stamp!=version){
                index=new LabelIndex(rules,file);
                version=stamp;
            }
            return index;
        } catch(Exception e){
            return null;
        }
    }

    private Map<String,String> matches(LabelIndex data, DiagnosisDTO dx){
        if(data==null)return Map.of();
        var hits=new LinkedHashMap<>(data.lookup(dx.diagnosisCode(),dx.diagnosisName()));
        hits.keySet().removeIf(code->data.products.get(code).expiry().isBefore(LocalDate.now()));
        return hits;
    }

    void cache(DiagnosisDTO dx,Set<String> terms,RxMapper db){
        var data=current();
        var hits=matches(data,dx);
        if(hits.isEmpty())return;
        var preferred=new HashSet<String>();
        for(String term:terms)preferred.addAll(data.search(term));
        var seen=new HashSet<String>();
        // One product per ingredient avoids twelve brands crowding out other options.
        hits.keySet().stream().sorted(Comparator.<String>comparingInt(code->preferred.contains(code)?0:1)
                .thenComparingInt(code->data.products.get(code).label().length()))
            .map(data.products::get).filter(p->seen.add(p.ingredient())).limit(12)
            .forEach(p->db.cacheProduct(p.code(),p.name(),p.spec(),p.unit(),p.ingredient(),p.source()));
    }

    List<String> search(String keyword,RxMapper db){
        var data=current();
        if(data==null||keyword==null||keyword.isBlank())return List.of();
        var seen=new HashSet<String>();
        var codes=data.search(keyword.strip()).stream().map(data.products::get)
                .filter(Objects::nonNull).filter(p->!p.expiry().isBefore(LocalDate.now()))
                .filter(p->seen.add(p.ingredient())).limit(20).toList();
        codes.forEach(p->db.cacheProduct(p.code(),p.name(),p.spec(),p.unit(),p.ingredient(),p.source()));
        return codes.stream().map(LabelIndex.Product::code).toList();
    }

    Map<String,String> evidence(DiagnosisDTO dx,RxMapper db){
        var data=current();
        var hits=matches(data,dx);
        if(hits.isEmpty())return Map.of();
        var verified=new LinkedHashMap<String,String>();
        for(var d:db.byCodes(List.copyOf(hits.keySet()))){
            var p=data.products.get(d.drugCode());
            if(p!=null && p.name().equals(d.name()) && p.spec().equals(d.specification()) &&
                    p.unit().equals(d.unit()) && p.ingredient().equals(d.ingredient()) &&
                    p.source().equals(d.sourceVersion()))verified.put(p.code(),hits.get(p.code()));
        }
        return verified;
    }
}
