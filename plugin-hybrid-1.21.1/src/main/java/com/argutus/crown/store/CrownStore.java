package com.argutus.crown.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for CrownData (crown.yml) — house pattern, mirrors FaithStore. */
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

    public void save(CrownData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        y.save(file);
    }
}
