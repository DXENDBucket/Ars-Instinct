package dev.arsinstinct.api;

import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.common.spell.method.*;
import dev.arsconflux.api.casting.*;
import dev.arsconflux.api.glyph.*;
import dev.arsconflux.api.resource.*;
import dev.arsconflux.api.projectile.CarrierRegistry;
import dev.arsinstinct.platform.NativePrograms;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Native Ars tools using the real native Ars pool. Does not create a second pool or fake player. */
public class NativeSpellBackend implements CombatBackend {
    private PhasedToolCasts.Handle channel;
    /** One backend per controller/actor when using multi-phase tools. */
    protected int phasedHoldTicks(LivingEntity actor,ItemStack tool,Program program) {return dev.arsinstinct.platform.InstinctConfig.phasedHoldTicks();}
    @Override public void stop(LivingEntity actor) {if(channel!=null){channel.cancel();channel=null;}}
    @Override public boolean busy(LivingEntity actor) {
        if(channel!=null){if(channel.active())return true;channel=null;}
        return CombatBackend.super.busy(actor);
    }
    @Override public List<Program> programs(LivingEntity actor,ItemStack tool) {
        var provider=PhasedToolCasts.of(tool);
        if(provider==null)return NativePrograms.programs(tool);
        if(!dev.arsinstinct.platform.InstinctConfig.phasedCasting())return List.of();
        var result=new ArrayList<Program>();
        for(var program:provider.programs(actor,tool)) {
            var view=phaseDescription(program.phases());
            if(view!=null)result.add(new Program(program.slot(),view,program.phases()));
        }
        return List.copyOf(result);
    }
    /** Read-only planning view. Targeting follows the first direct form, intent the first labelled ability.
     * Temporal forms consume earlier results and are never independently aimed or executed here. */
    protected Spell phaseDescription(List<Spell> phases) {
        Spell aiming=null,ability=null;
        for(var phase:phases) {
            if(phase.isEmpty())continue;
            var method=phase.getCastMethod();
            if(aiming==null&&(method==MethodSelf.INSTANCE||method==MethodTouch.INSTANCE||method==MethodProjectile.INSTANCE
                    ||RayForms.supports(method)||CarrierRegistry.of(method)!=null))aiming=phase;
            if(ability==null&&ProgramIntent.of(phase).known())ability=phase;
        }
        if(aiming==null||ability==null)return null;
        var parts=new ArrayList<AbstractSpellPart>();parts.add(aiming.getCastMethod());
        for(var part:ArsSpellAccess.parts(aiming).subList(1,ArsSpellAccess.parts(aiming).size())) {
            if(!(part instanceof AbstractAugment))break;parts.add(part);
        }
        var primary=ProgramIntent.of(ability).primary();var tail=ArsSpellAccess.parts(ability);
        parts.addAll(tail.subList(tail.indexOf(primary),tail.size()));
        return new Spell(parts);
    }
    @Override public void select(LivingEntity actor,ItemStack tool,Program program) {
        var provider=PhasedToolCasts.of(tool);
        if(provider!=null)provider.select(tool,program.slot());else NativePrograms.select(tool,program.slot());
    }
    @Override public SpellAbility describe(LivingEntity actor,ItemStack tool,Spell spell) {
        if(!ProgramIntent.of(spell).known())return null;
        var method=spell.getCastMethod();
        if(method==MethodTouch.INSTANCE)return new SpellAbility(true,touchRange(actor,tool,spell),0,0);
        if(method==MethodSelf.INSTANCE)return new SpellAbility(true,12,0,0);
        if(RayForms.supports(method))return new SpellAbility(false,RayForms.range(context(actor,tool,spell)),0,0);
        if(method==MethodProjectile.INSTANCE||CarrierRegistry.of(method)!=null)return new SpellAbility(false,48,0,0);
        return null;
    }
    protected SpellContext context(LivingEntity actor,ItemStack tool,Spell spell) {return SpellContext.fromEntity(spell,actor,tool);}
    protected double touchRange(LivingEntity actor,ItemStack tool,Spell spell) {return 3;}
    /** Resolve through the native interaction entry point; subclasses with their own active-cast
     * policy should reuse this dispatch instead of calling SpellResolver.onCast unconditionally. */
    protected boolean resolve(LivingEntity actor,ItemStack tool,InteractionHand hand,Program program) {
        var resolver=new SpellResolver(context(actor,tool,program.spell())).withSilent(true);
        return EntityCastDispatch.resolve(resolver,actor,tool,hand,touchRange(actor,tool,program.spell()));
    }
    @Override public LivingEntity recipient(LivingEntity actor,ItemStack tool,LivingEntity enemy,Program program,SpellAbility ability) {
        if(!RayForms.supports(program.spell().getCastMethod()))return CombatBackend.super.recipient(actor,tool,enemy,program,ability);
        return CombatTargets.recipient(actor,enemy,program.spell(),ability.range(),
                target->useful(actor,target,program.spell())&&RayForms.canHit(actor,target,context(actor,tool,program.spell())));
    }
    @Override public boolean useful(LivingEntity actor,LivingEntity recipient,Spell spell) {
        return GlyphConditions.useful(ProgramIntent.of(spell).primary(),actor,recipient);
    }
    @Override public Budget budget(LivingEntity actor,ItemStack tool,Program program) {
        var quote=SpellBudgets.estimateSequence(program.phases().stream().map(s->context(actor,tool,s)).toList());
        return new Budget(quote.possible(),quote.affordable());
    }
    @Override public Map<net.minecraft.resources.ResourceLocation,Integer> cooldowns(LivingEntity actor,Program program) {
        var result=new LinkedHashMap<net.minecraft.resources.ResourceLocation,Integer>();
        for(var phase:program.phases())for(var quote:ActiveCasts.cooldowns(phase,actor,ActiveCastSource.CASTER_TOOL))result.merge(quote.key(),quote.duration(),Math::max);
        return Map.copyOf(result);
    }
    @Override public long readyAt(LivingEntity actor,Program program) {
        long ready=0;
        for(var phase:program.phases()) {
            var rejection=ActiveCasts.rejection(phase,actor,ActiveCastSource.CASTER_TOOL);
            if(rejection!=null)ready=Math.max(ready,actor.level().getGameTime()+Math.max(1,rejection.remainingTicks()));
        }
        return ready;
    }
    @Override public boolean available(LivingEntity actor,ItemStack tool,Program program) {
        if(readyAt(actor,program)>actor.level().getGameTime())return false;
        // Later temporal phases require a live BEGIN selection, so do not pre-validate them in isolation.
        var first=program.phases().stream().filter(s->!s.isEmpty()).findFirst().orElse(null);
        return first!=null&&new SpellResolver(context(actor,tool,first)).withSilent(true).canCast(actor);
    }
    @Override public boolean cast(LivingEntity actor,ItemStack tool,InteractionHand hand,Program program) {
        if(actor.level().isClientSide||actor.getItemInHand(hand)!=tool)return false;
        var provider=PhasedToolCasts.of(tool);
        if(provider!=null) {
            if(busy(actor)||!dev.arsinstinct.platform.InstinctConfig.phasedCasting())return false;
            var nativeProgram=provider.programs(actor,tool).stream().filter(p->p.slot()==program.slot()
                    &&new Program(p.slot(),program.spell(),p.phases()).equals(program)).findFirst().orElse(null);
            if(nativeProgram==null)return false;
            channel=provider.start(actor,tool,hand,nativeProgram,phasedHoldTicks(actor,tool,program),touchRange(actor,tool,program.spell()));
            return channel!=null&&channel.active();
        }
        return ActiveCasts.perform(program.spell(),actor,hand,ActiveCastSource.CASTER_TOOL,
                ()->resolve(actor,tool,hand,program),false,true);
    }
}
