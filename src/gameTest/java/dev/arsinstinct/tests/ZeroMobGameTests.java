package dev.arsinstinct.tests;

import com.github.ars_zero.common.glyph.*;
import com.github.ars_zero.common.item.multi.AbstractMultiPhaseCastDevice;
import com.github.ars_zero.common.spell.*;
import com.github.ars_zero.registry.ModItems;
import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.common.spell.method.*;
import com.hollingsworth.arsnouveau.common.spell.effect.*;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arsconflux.api.casting.*;
import dev.arsconflux.api.resource.*;
import dev.arsinstinct.api.*;
import dev.arsinstinct.platform.InstinctConfig;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("ars_instinct_zero") @PrefixGameTestTemplate(false)
public final class ZeroMobGameTests {
    private static ItemStack staff(Spell begin,Spell repeat,Spell end,int interval) {
        var stack=new ItemStack(ModItems.ARCHMAGE_SPELL_STAFF.get());
        new SpellCaster(30).setSpell(begin,0).setSpell(repeat,1).setSpell(end,2).saveToStack(stack);
        AbstractMultiPhaseCastDevice.setSlotTickDelay(stack,0,interval);
        return stack;
    }
    private static net.minecraft.world.entity.animal.Cow actor(GameTestHelper h,ItemStack tool) {
        var mob=h.spawn(EntityType.COW,2,3,2);mob.setNoAi(true);mob.setNoGravity(true);
        mob.setItemSlot(EquipmentSlot.MAINHAND,tool);MobMana.configure(mob,new MobMana.Profile(10000,0));
        CapabilityRegistry.getMana(mob).setMana(10000);return mob;
    }
    private static MultiPhaseCastContext active(LivingEntity actor) {
        return MultiPhaseCastContextRegistry.getActiveContextsForPlayer(actor.getUUID()).stream().findFirst().orElse(null);
    }
    private static PhasedToolCasts.Handle start(LivingEntity actor,ItemStack tool,int duration) {
        var provider=PhasedToolCasts.of(tool);
        return provider.start(actor,tool,InteractionHand.MAIN_HAND,provider.programs(actor,tool).getFirst(),duration,3);
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void logicalSlotsAndDisabledToolsNeverFlatten(GameTestHelper h) {
        var tool=staff(new Spell(MethodTouch.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(com.github.ars_zero.registry.ModGlyphs.TEMPORAL_CONTEXT_FORM,EffectHarm.INSTANCE),new Spell(),4);
        var mob=actor(h,tool);var backend=new NativeSpellBackend();
        var programs=backend.programs(mob,tool);
        h.assertTrue(programs.size()==1&&programs.getFirst().phases().size()==3,"A native three-phase group is one AI program");
        h.assertTrue(programs.getFirst().spell().getCastMethod()==MethodTouch.INSTANCE&&ProgramIntent.of(programs.getFirst().spell()).known(),"Touch selection + temporal harm has an aimed attack description");
        boolean previous=InstinctConfig.PHASED_CASTING.get();
        try{InstinctConfig.PHASED_CASTING.set(false);h.assertTrue(backend.programs(mob,tool).isEmpty(),"Disabled tools cannot fall through to thirty ordinary slots");}
        finally{InstinctConfig.PHASED_CASTING.set(previous);}
        h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=60)
    public static void realNpcTemporalTargetsRepeatPaymentAndNormalEnd(GameTestHelper h) {
        var tool=staff(new Spell(MethodTouch.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(com.github.ars_zero.registry.ModGlyphs.TEMPORAL_CONTEXT_FORM,EffectHarm.INSTANCE),new Spell(com.github.ars_zero.registry.ModGlyphs.TEMPORAL_CONTEXT_FORM,EffectHeal.INSTANCE),4);
        var mob=actor(h,tool);var target=h.spawn(EntityType.COW,4,3,2);target.setNoAi(true);target.setNoGravity(true);target.setHealth(12);
        SpellCombatGoal.aim(mob,mob.getEyePosition(),target.getEyePosition(),null);
        var handle=start(mob,tool,40);
        h.assertTrue(handle!=null&&handle.active(),"A real cow starts Zero without a fake player");
        var ctx=active(mob);
        h.runAfterDelay(2,()->{
            h.assertTrue(ctx!=null&&ctx.beginFinished&&!ctx.beginResults.isEmpty(),"Native BEGIN finished="+ctx.beginFinished+", results="+ctx.beginResults.size());
            h.assertTrue(ctx.beginResults.stream().anyMatch(r->r.targetEntity==target),"The clipped touch hit is the temporal target");
        });
        double afterBegin=CapabilityRegistry.getMana(mob).getCurrentMana();
        h.runAfterDelay(10,()->{
            h.assertTrue(ctx.tickCount>=8&&ctx.lastExecuteGameTick>=0,"Native repeat loop ran");
            h.assertTrue(CapabilityRegistry.getMana(mob).getCurrentMana()<afterBegin,"Repeats pay the same real native mana pool");
            float beforeEnd=target.getHealth();handle.finish();
            h.assertTrue(target.getHealth()>beforeEnd,"END consumes the last temporal target using the native heal");
            h.assertTrue(!handle.active()&&active(mob)==null,"Normal release unregisters the native context");
            h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void controllerPlansAndExecutesOneNativePhaseGroup(GameTestHelper h) {
        var tool=staff(new Spell(MethodTouch.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),
                new Spell(com.github.ars_zero.registry.ModGlyphs.TEMPORAL_CONTEXT_FORM,EffectHarm.INSTANCE),new Spell(),3);
        var mob=actor(h,tool);var target=h.spawn(EntityType.COW,4,3,2);target.setNoAi(true);target.setNoGravity(true);
        var backend=new NativeSpellBackend(){protected int phasedHoldTicks(LivingEntity actor,ItemStack stack,Program program){return 12;}};
        var controller=new SpellCombatController(backend);
        var plan=controller.select(mob,tool,target);
        h.assertTrue(plan!=null&&plan.recipient()==target&&plan.program().phases().size()==3,"Full controller selects the phase group's attack target and budget");
        SpellCombatGoal.aim(mob,backend.aimOrigin(mob,tool),target.getEyePosition(),plan.ability());
        h.assertTrue(controller.cast(mob,tool,InteractionHand.MAIN_HAND)&&backend.busy(mob),"Controller submits one channel without clearing it on success");
        h.runAfterDelay(5,()->h.assertTrue(target.getHealth()<target.getMaxHealth(),"AI's program executes native temporal damage, not its synthetic planning view"));
        h.runAfterDelay(16,()->{h.assertTrue(!backend.busy(mob)&&active(mob)==null,"AI channel ends and becomes available again");controller.stop(mob);h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void nativeRepeatIntervalAndHoldDuration(GameTestHelper h) {
        var tool=staff(new Spell(),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),new Spell(),5);
        var mob=actor(h,tool);mob.setHealth(3);
        var handle=start(mob,tool,13);h.assertTrue(handle!=null,"Empty BEGIN permits a native repeat phase");
        var ctx=active(mob);
        long unitCost=SpellBudgets.estimate(SpellContext.fromEntity(new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),mob,tool)).pools().stream().mapToLong(SpellBudgets.Pool::amount).sum();
        h.runAfterDelay(3,()->h.assertTrue(ctx.tickCount>=1&&ctx.hasFiredFirstTick,"First repeat is immediate after BEGIN"));
        h.runAfterDelay(10,()->{
            long repeats=(ctx.tickCount+4)/5;
            h.assertTrue(ctx.tickCount>=8&&Math.abs(CapabilityRegistry.getMana(mob).getCurrentMana()-(10000-repeats*unitCost))<.01,
                    "Native interval pays exactly once per five ticks, count="+ctx.tickCount+", unit="+unitCost+", balance="+CapabilityRegistry.getMana(mob).getCurrentMana());
        });
        h.runAfterDelay(16,()->{
            h.assertTrue(!handle.active()&&active(mob)==null,"Configured hold duration ends the channel");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void changedHandCancelsWithoutEndEffect(GameTestHelper h) {
        var tool=staff(new Spell(MethodSelf.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),4);
        var mob=actor(h,tool);mob.setHealth(3);var handle=start(mob,tool,30);var ctx=active(mob);
        mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.STICK));
        h.runAfterDelay(3,()->{
            h.assertTrue(!handle.active()&&active(mob)==null&&!ctx.isCasting,"Changed tool closes native/session state");
            h.assertTrue(mob.getHealth()==3,"Interruption does not create an END heal");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void exhaustedManaStopsRepeatsAndRestoresRegistry(GameTestHelper h) {
        var tool=staff(new Spell(MethodSelf.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),2);
        var mob=actor(h,tool);mob.setHealth(3);var handle=start(mob,tool,30);var ctx=active(mob);
        CapabilityRegistry.getMana(mob).setMana(0);
        h.runAfterDelay(3,()->{
            h.assertTrue(!handle.active()&&ctx.outOfMana&&active(mob)==null,"An unfunded repeat stops instead of casting for free");
            h.assertTrue(mob.getHealth()==3,"No unpaid repeat or END effect");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=70)
    public static void onePreparationAndOneCooldownCommitForAllPhases(GameTestHelper h) {
        var tool=staff(new Spell(MethodSelf.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),3);
        var mob=actor(h,tool);mob.setHealth(3);var owner=mob.getUUID();
        int[] commits={0},closedTokens={0};long[] cooldownUntil={0};
        var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ars_instinct_zero","timing_"+mob.getId());
        ActiveCasts.register(id,new ActiveCastProvider(){
            public boolean supports(Spell spell){return true;}
            public boolean chantingEnabled(ActiveCastRequest r){return r.caster().getUUID().equals(owner);}
            public List<Integer> chantTicks(ActiveCastRequest r){return List.of(6);}
            public CastRejection rejection(ActiveCastRequest r){return r.caster().getUUID().equals(owner)&&r.caster().level().getGameTime()<cooldownUntil[0]?new CastRejection(null,20):null;}
            public void released(ActiveCastRequest r,List<Spell> phases){if(r.caster().getUUID().equals(owner)){commits[0]++;cooldownUntil[0]=r.caster().level().getGameTime()+100;}}
            public void chantProgress(ActiveCastRequest r,UUID token,int duration,int remaining){if(r.caster().getUUID().equals(owner)&&remaining==0)closedTokens[0]++;}
        });
        var handle=start(mob,tool,16);
        h.assertTrue(handle!=null&&active(mob)==null&&ActiveCasts.isChanting(mob),"One queued preparation, no premature native phase");
        h.runAfterDelay(27,()->{
            h.assertTrue(!handle.active()&&active(mob)==null,"Hold duration starts after preparation");
            h.assertTrue(commits[0]==1&&closedTokens[0]==1,"Repeats and END do not re-chant or recommit the shared cooldown");
            h.assertTrue(mob.getHealth()>3,"TICK and END still execute during the admitted use's cooldown");
            h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void twoActorsKeepSeparateContextsAndGoalStopCancels(GameTestHelper h) {
        var tool=staff(new Spell(MethodSelf.INSTANCE,com.github.ars_zero.registry.ModGlyphs.SELECT_EFFECT),new Spell(MethodSelf.INSTANCE,EffectHeal.INSTANCE),new Spell(),5);
        var one=actor(h,tool);var otherTool=tool.copy();var two=h.spawn(EntityType.COW,5,3,2);two.setNoAi(true);two.setNoGravity(true);
        two.setItemSlot(EquipmentSlot.MAINHAND,otherTool);MobMana.configure(two,new MobMana.Profile(10000,0));CapabilityRegistry.getMana(two).setMana(10000);
        var first=start(one,tool,30);var backend=new NativeSpellBackend();var p=backend.programs(two,otherTool).getFirst();
        h.assertTrue(backend.cast(two,otherTool,InteractionHand.MAIN_HAND,p),"Backend starts a second real actor");
        h.assertTrue(active(one)!=active(two)&&active(one).playerId.equals(one.getUUID())&&active(two).playerId.equals(two.getUUID()),"Native contexts are cast- and actor-specific");
        new SpellCombatController(backend).stop(two);
        h.assertTrue(active(two)==null&&first.active(),"Stopping one caller leaves the other actor intact");
        first.cancel();first.cancel();h.assertTrue(active(one)==null,"Cancellation is idempotent");h.succeed();
    }
}
