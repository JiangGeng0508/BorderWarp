package com.zinzinc.borderwarp.compat;

import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;

/** Versions whose internal integration points are exercised by the compatibility tests. */
public enum OptionalMod {
    SABLE("sable", "2.0.6"),
    SIMULATED("simulated", "1.3.2"),
    VOXY("voxy", "0.2.20-beta+neoforge");

    private final String id;
    private final String supportedVersion;

    OptionalMod(String id, String supportedVersion) {
        this.id = id;
        this.supportedVersion = supportedVersion;
    }

    public String id() { return id; }
    public String supportedVersion() { return supportedVersion; }

    @Nullable public String installedVersion() {
        var list = LoadingModList.get();
        if (list == null) return null;
        var file = list.getModFileById(id);
        if (file == null) return null;
        for (var info : file.getMods()) {
            if (info.getModId().equals(id)) return info.getVersion().toString();
        }
        return null;
    }

    public boolean supports(@Nullable String version) { return supportedVersion.equals(version); }
    public boolean isSupported() { return supports(installedVersion()); }
}
