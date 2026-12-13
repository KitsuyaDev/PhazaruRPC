package dev.kitsuya.rpc;

import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.ability.skill.Skill;
import io.github.manasmods.tensura.storage.TensuraStorages;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import java.util.*;

record Progress(double ep, List<String> unique, boolean available) {
    Progress(double ep, List<String> unique) { this(ep, unique, true); }
    static final Progress EMPTY = new Progress(-1, List.of(), false);
    static final int LIMIT = 128;

    static Progress read(Player player, int mask) {
        if (mask == 0 || !ModList.get().isLoaded("tensura")) return EMPTY;
        try {
            return Bridge.snapshot(player, mask);
        } catch (RuntimeException | LinkageError unavailable) {
            return EMPTY;
        }
    }

    // Isolate optional mod references until the loader confirms availability.
    private static class Bridge {
        static Progress snapshot(Player player, int mask) {
            double ep = (mask & 1) == 0 ? -1 : TensuraStorages.getExistenceFrom(player).getEP();
            var unique = new TreeSet<String>();

            if ((mask & 2) != 0) {
                for (var instance : SkillAPI.getSkillsFrom(player).getLearnedSkills()) {
                    if (!(instance.getSkill() instanceof Skill skill)) continue;
                    if (skill.getType() == Skill.SkillType.UNIQUE && unique.size() < LIMIT) {
                        String id = instance.getSkillId().toString();
                        if (id.length() <= 160) unique.add(id);
                    }
                }
            }
            return new Progress(Double.isFinite(ep) && ep >= 0 ? ep : -1,
                    List.copyOf(unique));
        }
    }
}


