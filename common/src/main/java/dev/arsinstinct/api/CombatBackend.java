package dev.arsinstinct.api;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One integration for a tool/resource system, not one AI implementation per creature. Server-thread only. */
public interface CombatBackend {
    /** spell is the AI description; phases are the original executable recipes. */
    record Program(int slot,Spell spell,List<Spell> phases) {
        public Program {Objects.requireNonNull(spell);phases=List.copyOf(phases);if(phases.isEmpty())throw new IllegalArgumentException("No phases");}
        public Program(int slot,Spell spell){this(slot,spell,List.of(spell));}
        // Ars 4 re-reads fresh Spell instances. Compare recipes, not object identity.
        @Override public boolean equals(Object other) {
            if(!(other instanceof Program p)||slot!=p.slot()||phases.size()!=p.phases().size())return false;
            for(int i=0;i<phases.size();i++)if(!dev.arsconflux.api.glyph.ArsSpellAccess.parts(phases.get(i))
                    .equals(dev.arsconflux.api.glyph.ArsSpellAccess.parts(p.phases().get(i))))return false;
            return true;
        }
        @Override public int hashCode() {
            int hash=slot;for(var phase:phases)hash=31*hash+dev.arsconflux.api.glyph.ArsSpellAccess.parts(phase).hashCode();return hash;
        }
    }
    record Budget(boolean possible,boolean affordable) {
        public static final Budget UNKNOWN=new Budget(false,false);
    }
    List<Program> programs(LivingEntity actor,ItemStack tool);
    SpellAbility describe(LivingEntity actor,ItemStack tool,Spell spell);
    Budget budget(LivingEntity actor,ItemStack tool,Program program);
    boolean available(LivingEntity actor,ItemStack tool,Program program);
    boolean cast(LivingEntity actor,ItemStack tool,InteractionHand hand,Program program);
    /** Cancel caller-owned ongoing channels on goal removal/unload. */
    default void stop(LivingEntity actor) {}
    default void select(LivingEntity actor,ItemStack tool,Program program) {}
    /** Relative preference among usable programs. Cannot bypass shared cooldown fairness or payment. */
    default double selectionWeight(LivingEntity actor,ItemStack tool,Program program) {return 1;}
    default boolean busy(LivingEntity actor) {return dev.arsconflux.api.casting.ActiveCasts.isChanting(actor)
            ||dev.arsconflux.api.execution.ExecutionSessions.isCasting(actor);}
    default long readyAt(LivingEntity actor,Program program) {return 0;}
    /** Native shared keys and durations, if known. Read-only; no forced generic cooldown. */
    default Map<ResourceLocation,Integer> cooldowns(LivingEntity actor,Program program) {return Map.of();}
    default LivingEntity recipient(LivingEntity actor,ItemStack tool,LivingEntity enemy,Program program,SpellAbility ability) {
        return CombatTargets.recipient(actor,enemy,program.spell(),ability.range(),e->useful(actor,e,program.spell()));
    }
    default boolean useful(LivingEntity actor,LivingEntity recipient,Spell spell) {return true;}
    default Vec3 aimOrigin(LivingEntity actor,ItemStack tool) {return actor.getEyePosition();}
}
