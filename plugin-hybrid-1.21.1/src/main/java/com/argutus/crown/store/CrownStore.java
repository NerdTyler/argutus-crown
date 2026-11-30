package com.argutus.crown.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * YAML persistence for CrownData (crown.yml) — house pattern, mirrors FaithStore.
 * SPEC preamble trace: crown.yml is Crown's whole persisted state; the codec keys
 * written here are frozen format (a rename breaks saved data, never a cleanup).
 */
public final class CrownStore {
    private final File file;

    public CrownStore(File dataFolder) { this.file = new File(dataFolder, "crown.yml"); }

    @SuppressWarnings("unchecked")
    public CrownData load() {
        if (!file.exists()) return new CrownData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : new String[]{"subjects", "claims", "occupations", "pretenders", "coalitions",
                "unions", "proposals", "fabrications"}) m.put(key, y.getMapList(key));
        for (String key : new String[]{"exhaustion", "infamy", "prestige", "claimChips",
                "leaderHistory", "leaderSince", "lastOwner", "weeklyMarks"}) {
            var sec = y.getConfigurationSection(key);
            Map<String, Object> inner = new LinkedHashMap<>();
            if (sec != null) for (String k : sec.getKeys(false)) inner.put(k, sec.get(k));
            m.put(key, inner);
        }
        for (String key : new String[]{"legitimacyEvents", "lostClaims", "cores", "missions", "monuments", "warsEnded", "warWatch", "claimantPool"})
            m.put(key, y.getStringList(key));
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("catchUpDone", y.getBoolean("catchUpDone", false));
        m.put("claimSeq", y.getInt("claimSeq", 0));
        m.put("proposalSeq", y.getInt("proposalSeq", 0));
        m.put("pretenderSeq", y.getInt("pretenderSeq", 0));
        m.put("coalitionSeq", y.getInt("coalitionSeq", 0));
        return CrownData.fromMap(m);
    }

    /**
     * 1.2.1 (MED-8): temp file + atomic rename - a crash/power-loss
     * mid-save can no longer corrupt Crown's only copy of its dataset.
     */
    public void save(CrownData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        y.save(tmp);
        try {
            Files.move(tmp.toPath(), file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
