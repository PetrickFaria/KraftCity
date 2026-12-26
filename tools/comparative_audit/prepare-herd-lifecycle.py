"""Prepare native breeder feeding and butcher surplus tests for the audit."""
from pathlib import Path
import re
import runpy
import sys

target = Path(sys.argv[1])
tool = runpy.run_path('tools/run_gametest_shards.py')
annotation = tool['ANNOTATION']
docs, _, _ = tool['discover']()
species_source = Path('src/main/java/br/com/kraftcity/industry/HerdQuotas.java').read_text()
feeds = dict(COW='WHEAT', CHICKEN='WHEAT_SEEDS', SHEEP='WHEAT', MOOSHROOM='WHEAT',
             ARMADILLO='SPIDER_EYE', GOAT='WHEAT', SNIFFER='TORCHFLOWER_SEEDS',
             TURTLE='SEAGRASS', PANDA='BAMBOO')
cases = []
for role in ('BREEDER', 'BUTCHER'):
    entries = re.search(fr'List<Species> {role} = List\.of\(([^;]+)\);', species_source)[1]
    for species in re.findall(r'Species\.(\w+)', entries):
        method = f'audit_lifecycle_{role.lower()}_{species.lower()}'
        case = (f'auditBreed(h, HerdQuotas.Species.{species}, Items.{feeds[species]});'
                if role == 'BREEDER' else f'auditSlaughter(h, HerdQuotas.Species.{species});')
        cases.append(f'''
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1000, environment="residenciasaldeoes:batch/{method}")
    public static void {method}(GameTestHelper h) {{
        {case}
    }}
''')
helpers = '''
    private static void auditBreed(GameTestHelper h, HerdQuotas.Species species, Item feed) {
        var f = resourcePen(h, Profession.BREEDER);
        level(f, 2, 25);
        check(IndustrialRules.selectSize(f.l, f.s, 9), "breeder room");
        configure(f, species, 3);
        var first = penAnimal(f, species.type, f.p.east());
        var second = penAnimal(f, species.type, f.p.east(2).south());
        first.setNoAi(true);
        second.setNoAi(true);
        if (species == HerdQuotas.Species.PANDA) {
            f.l.setBlockAndUpdate(f.p.south(2), Blocks.DIRT.defaultBlockState());
            f.l.setBlockAndUpdate(f.p.south(2).above(), Blocks.BAMBOO.defaultBlockState());
        }
        f.s.setItem(0, new ItemStack(feed, 2));
        check(first.isFood(f.s.getItem(0)) && second.isFood(f.s.getItem(0)), "wrong native feed for " + species);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> {
            var offspring = f.l.getEntitiesOfClass(Animal.class, IndustrialWork.area(f.l, f.s),
                animal -> animal.getType() == species.type && animal.isBaby());
            if (species == HerdQuotas.Species.TURTLE)
                check(first.isInLove() && second.isInLove(), "the turtles were not brought to their native mating state");
            else
                check(offspring.size() == 1 && ButcherWork.recordedAnimalCount(f.s) == 3,
                    "the breeder did not produce and admit exactly one " + species + ": " + f.s.industry);
            check(first.isAlive() && second.isAlive() && count(f, feed) == 0,
                "one pairing must debit exactly two feed items and protect both parents");
        }).thenExecute(() -> {
            f.v.discard();
            first.discard();
            second.discard();
        }).thenSucceed();
    }

    private static void auditSlaughter(GameTestHelper h, HerdQuotas.Species species) {
        var f = resourcePen(h, Profession.BUTCHER);
        configure(f, species, 1);
        f.s.setItem(EmploymentData.TOOL, new ItemStack(Items.IRON_AXE));
        var breeder = penAnimal(f, species.type, f.p.west(2));
        breeder.setNoAi(true);
        f.v.setNoAi(false);
        var surplus = new Animal[1];
        h.startSequence().thenWaitUntil(() -> {
            check(ButcherWork.recordedAnimalCount(f.s) == 1, "register the permanent " + species);
        }).thenExecute(() -> {
            surplus[0] = penAnimal(f, species.type, f.p.east(2));
            surplus[0].setNoAi(true);
        }).thenWaitUntil(() -> {
            check(!surplus[0].isAlive() && breeder.isAlive() && ButcherWork.recordedAnimalCount(f.s) == 1,
                "actual slaughter of only the surplus " + species + "; worker=" + f.v.position() + " data=" + f.s.industry);
        }).thenExecute(() -> { f.v.discard(); breeder.discard(); }).thenSucceed();
    }
'''
for relative, source in docs.items():
    dest = target / relative
    dest.parent.mkdir(parents=True, exist_ok=True)
    cleaned = annotation.sub(lambda m: m[0][len(m[1]):], source)
    if relative.name == 'IndustryGameTests.java':
        cleaned = cleaned[:cleaned.rindex('}')] + helpers + ''.join(cases) + '}\n'
    dest.write_text(cleaned)
print(f'{len(cases)} lifecycle scenarios')
