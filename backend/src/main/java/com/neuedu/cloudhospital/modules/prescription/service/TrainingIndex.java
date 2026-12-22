package com.neuedu.cloudhospital.modules.prescription.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Exact names only. A missing mapping never grants drug eligibility. */
public final class TrainingIndex {
    private final Map<String,String> byName = new HashMap<>();
    private final Map<String,String> canonical = new HashMap<>();

    public TrainingIndex(Path rules) throws IOException {
        for (String line : Files.readAllLines(rules)) {
            var columns = line.replace("\uFEFF","").strip().split("\\s+");
            String code = columns[0];
            if (canonical.put(code,columns[1]) != null) throw new IOException("Duplicate diagnosis code");
            for (String name : (columns[1]+"|"+columns[2]).split("\\|")) {
                if (byName.put(key(name),code) != null) throw new IOException("Ambiguous diagnosis alias");
            }
        }
    }

    private static String key(String name) {
        return name.replaceAll("[\\s，,（）()]","").toUpperCase(Locale.ROOT);
    }

    public String normalize(String code,String name) {
        String raw = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
        String exact = byName.get(key(name));
        if (exact == null) return raw;
        if (raw.isEmpty() || raw.equals(exact) || raw.equals(exact.replace(".",""))
                || raw.equals(exact+".9") || raw.matches(java.util.regex.Pattern.quote(exact)+"0{1,3}"))
            return exact;
        return raw;
    }

    boolean unmapped(String code,String name) {
        return !canonical.containsKey(code.toUpperCase(Locale.ROOT)) && !byName.containsKey(key(name));
    }

    public boolean matches(String code,String name) {
        return code.equals(byName.get(key(name)));
    }

    public boolean knowsName(String name) {
        return byName.containsKey(key(name));
    }

}
