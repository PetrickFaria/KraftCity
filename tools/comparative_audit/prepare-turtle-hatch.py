"""Project one native turtle reproduction scenario for the final compatibility audit."""
from pathlib import Path
import runpy
import sys

target = Path(sys.argv[1])
tool = runpy.run_path('tools/run_gametest_shards.py')
docs, _, _ = tool['discover']()
annotation = tool['ANNOTATION']
test = '''
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1000,
              environment="residenciasaldeoes:batch/audit_turtle_hatches")
    public static void audit_turtle_hatches_from_breeder_feeding(GameTestHelper h) {
        var f = resourcePen(h, Profession.BREEDER);
        level(f, 2, 25);
        check(IndustrialRules.selectSize(f.l, f.s, 9), "breeder room");
        configure(f, HerdQuotas.Species.TURTLE, 3);
        for (var pos : BlockPos.betweenClosed(f.p.offset(-4, 0, -4), f.p.offset(4, 0, 4))) {
            if (!pos.equals(f.p)) {
                f.l.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(pos, Blocks.SAND.defaultBlockState());
            }
            if (Math.abs(pos.getX() - f.p.getX()) == 4 || Math.abs(pos.getZ() - f.p.getZ()) == 4) {
                f.l.setBlockAndUpdate(pos.above(), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
        var first = penAnimal(f, EntityType.TURTLE, f.p.east());
        var second = penAnimal(f, EntityType.TURTLE, f.p.east().south());
        first.setHomePos(first.blockPosition());
        second.setHomePos(second.blockPosition());
        first.setNoAi(true);
        second.setNoAi(true);
        f.s.setItem(0, new ItemStack(Items.SEAGRASS, 2));
        f.v.setNoAi(false);
        var eggs = new BlockPos[1];
        var elapsed = new int[1];
        h.startSequence().thenWaitUntil(() ->
            check(first.isInLove() && second.isInLove() && count(f, Items.SEAGRASS) == 0,
                    "both turtles must be fed by the breeder; first=" + first.position() + "/" + first.isInLove()
                        + " second=" + second.position() + "/" + second.isInLove()
                        + " worker=" + f.v.position() + " feed=" + count(f, Items.SEAGRASS)
                        + " registered=" + ButcherWork.recordedAnimalCount(f.s))
        ).thenExecute(() -> {
            first.setNoAi(false);
            second.setNoAi(false);
        }).thenWaitUntil(() -> {
            for (var pos : BlockPos.betweenClosed(f.p.offset(-3, 1, -3), f.p.offset(3, 1, 3))) {
                if (f.l.getBlockState(pos).is(Blocks.TURTLE_EGG)) {
                    eggs[0] = pos.immutable();
                    return;
                }
            }
            String state = "first=" + first.position() + " love=" + first.isInLove() + " egg=" + first.hasEgg()
                + " digging=" + first.isLayingEgg() + " path=" + first.getNavigation().getTargetPos()
                + " second=" + second.position() + " love=" + second.isInLove() + " egg=" + second.hasEgg()
                + " digging=" + second.isLayingEgg() + " path=" + second.getNavigation().getTargetPos();
            if (elapsed[0]++ % 100 == 0) System.out.println("TURTLE_NATIVE_TRACE " + elapsed[0] + " " + state);
            check(false, "turtles did not lay an egg block on native sand; " + state);
        }).thenExecute(() -> f.l.setDayTime(21500)).thenIdle(2).thenExecute(() -> {
            var state = f.l.getBlockState(eggs[0]);
            int litter = state.getValue(net.minecraft.world.level.block.TurtleEggBlock.EGGS);
            // Exercise the native random-tick handler at the normal hatching time.
            for (int tick = 0; tick < 3; tick++) {
                f.l.getBlockState(eggs[0]).randomTick(f.l, eggs[0], f.l.getRandom());
            }
            var hatchlings = f.l.getEntitiesOfClass(Animal.class, IndustrialWork.area(f.l, f.s),
                animal -> animal.getType() == EntityType.TURTLE && animal.isBaby());
            check(hatchlings.size() == litter && first.isAlive() && second.isAlive(),
                    "vanilla hatching did not produce the recorded clutch or lost a parent");
            f.v.discard();
            first.discard();
            second.discard();
            hatchlings.forEach(Animal::discard);
        }).thenSucceed();
    }
'''
for relative, source in docs.items():
    dest = target / relative
    dest.parent.mkdir(parents=True, exist_ok=True)
    cleaned = annotation.sub(lambda m: m[0][len(m[1]):], source)
    if relative.name == 'IndustryGameTests.java':
        cleaned = cleaned[:cleaned.rindex('}')] + test + '}\n'
    dest.write_text(cleaned)
