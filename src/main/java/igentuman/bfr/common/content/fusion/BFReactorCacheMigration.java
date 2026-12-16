package igentuman.bfr.common.content.fusion;

import igentuman.bfr.common.BetterFusionReactor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import mekanism.api.NBTConstants;
import mekanism.common.Mekanism;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.level.LevelEvent;

public final class BFReactorCacheMigration {

    private static final String LEGACY_KEY = "mekanism_fusionreactor";

    private BFReactorCacheMigration() {
    }

    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !Level.OVERWORLD.equals(level.dimension())) {
            return;
        }

        Path dataDir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data");
        try {
            stageCaches(dataDir, level.getDataStorage());
        } catch (IOException e) {
            Mekanism.logger.error("Could not stage Better Fusion Reactor caches from {}", dataDir.resolve(LEGACY_KEY + ".dat"), e);
        }
    }

    static void stageCaches(Path dataDir, DimensionDataStorage storage) throws IOException {
        String newKey = Mekanism.MODID + "_" + BetterFusionReactor.fusionReactorManager.getNameLower();
        Path destination = dataDir.resolve(newKey + ".dat");
        if (!Files.notExists(destination) || Files.notExists(dataDir.resolve(LEGACY_KEY + ".dat"))) {
            return;
        }

        int version = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        CompoundTag root = storage.readTagFromDisk(LEGACY_KEY, version);
        ListTag candidates = findCandidates(root.getCompound("data").getList(NBTConstants.CACHE, Tag.TAG_COMPOUND));
        if (candidates.isEmpty()) {
            return;
        }

        CompoundTag data = new CompoundTag();
        data.put(NBTConstants.CACHE, candidates);
        root.put("data", data);

        Path temp = Files.createTempFile(dataDir, newKey + "-", ".tmp");
        try {
            NbtIo.writeCompressed(root, temp.toFile());
            Files.move(temp, destination);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static ListTag findCandidates(ListTag legacyCaches) {
        Set<UUID> seen = new HashSet<>();
        Set<UUID> duplicates = new HashSet<>();
        ListTag candidates = new ListTag();
        for (int i = 0; i < legacyCaches.size(); i++) {
            CompoundTag entry = legacyCaches.getCompound(i);
            if (entry.hasUUID(NBTConstants.INVENTORY_ID)) {
                UUID id = entry.getUUID(NBTConstants.INVENTORY_ID);
                if (!seen.add(id)) {
                    duplicates.add(id);
                }
                if (entry.contains(ReactorConstants.NBT_CURRENT_REACTIVITY, Tag.TAG_FLOAT)
                      || entry.contains(ReactorConstants.NBT_TARGET_REACTIVITY, Tag.TAG_FLOAT)
                      || entry.contains(ReactorConstants.NBT_ERROR_LEVEL, Tag.TAG_FLOAT)
                      || entry.contains(ReactorConstants.NBT_LASER_SHOOT_COUNTDOWN, Tag.TAG_INT)) {
                    CompoundTag candidate = entry.copy();
                    candidate.putBoolean(BFReactorCache.UNCLAIMED_LEGACY, true);
                    candidates.add(candidate);
                }
            }
        }
        candidates.removeIf(entry -> duplicates.contains(((CompoundTag) entry).getUUID(NBTConstants.INVENTORY_ID)));
        return candidates;
    }
}
