"""Run the equipment, military mode and shift combinations on the native server."""
import argparse
from itertools import product
from pathlib import Path
from shutil import copytree

root = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('destination', type=Path)
args = parser.parse_args()
copytree(root / 'src/gametest/java', args.destination)
fixture = args.destination / 'br/com/kraftcity/test/MilitaryGameTests.java'

helper = '''
    private static void auditMilitaryMatrix(GameTestHelper h, Military.Mode mode, Military.Shift shift,
                                            boolean archer) {
        var f = fixture(h);
        clearTestHostiles(f);
        mode(f, mode);
        f.s.military.putString("shift", shift.name());
        f.s.setChanged();
        ForgeFixtures.setDayTime(f.l, shift == Military.Shift.NIGHT ? 15000 : 1000);
        check(Military.onDuty(f.l, f.s), "Expected on-duty shift " + shift);
        for (int x = 1; x <= 4; x++) f.l.setBlockAndUpdate(f.p.east(x), Blocks.STONE.defaultBlockState());
        f.l.setBlockAndUpdate(f.p.south(), Blocks.STONE.defaultBlockState());
        f.v.setOnGround(true);
        f.s.equipment.setItem(0, new ItemStack(archer ? Items.BOW : Items.IRON_SWORD));
        if (archer) f.s.setItem(0, new ItemStack(Items.ARROW, 12));
        if (mode == Military.Mode.FOLLOW) {
            f.player.setPos(Vec3.atBottomCenterOf(f.p.south().above()));
            f.l.addNewPlayer(f.player);
        }
        var type = archer ? EntityType.SKELETON : EntityType.ZOMBIE;
        Military.select(f.s, type, true);
        var target = mob(f, type, archer ? 4 : 1);
        target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        float health = target.getHealth();
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> check(target.getHealth() < health
                && (!archer || f.s.countItem(Items.ARROW) < 12),
                "No military damage at " + mode + "/" + shift + "; soldier=" + f.v.position()
                        + " target=" + target.position() + " health=" + target.getHealth()))
            .thenExecute(() -> {
                target.discard();
                f.v.discard();
                if (mode == Military.Mode.FOLLOW) f.player.discard();
            }).thenSucceed();
    }
'''
methods = []
for weapon, mode, shift in product(('sword', 'bow'), ('FREE', 'GUARD', 'FOLLOW'), ('DAY', 'NIGHT', 'INTEGRAL')):
    method = f'audit_military_matrix_{weapon}_{mode.lower()}_{shift.lower()}'
    bow = str(weapon == 'bow').lower()
    methods.append(f'''
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=450, environment="residenciasaldeoes:batch/{method}")
    public static void {method}(GameTestHelper h) {{
        auditMilitaryMatrix(h, Military.Mode.{mode}, Military.Shift.{shift}, {bow});
    }}
''')
source = fixture.read_text(encoding='utf-8')
fixture.write_text(source[:source.rindex('}')] + helper + ''.join(methods) + '}\n', encoding='utf-8')
