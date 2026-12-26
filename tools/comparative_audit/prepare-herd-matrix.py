from pathlib import Path
import re
import sys

repo = Path(sys.argv[1])
source = repo / 'src/main/java/br/com/kraftcity/industry/HerdQuotas.java'
fixture = repo / 'src/gametest/java/br/com/kraftcity/test/IndustryGameTests.java'
file = Path(sys.argv[2]) / 'br/com/kraftcity/test/IndustryGameTests.java'
file.parent.mkdir(parents=True, exist_ok=True)

helper = '''
    private static void auditHerdIntake(GameTestHelper h, Profession role, HerdQuotas.Species species) {
        var f = resourcePen(h, role);
        configure(f, species, 1);
        var animal = penAnimal(f, species.type, f.p.east(2));
        animal.setNoAi(true);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> check(animal.isAlive()
                && ButcherWork.recordedAnimalCount(f.s) == 1
                && animal.getPersistentData().read("KCHerdWorker", net.minecraft.core.UUIDUtil.CODEC)
                        .filter(f.v.getUUID()::equals).isPresent(),
                role + " did not admit and bind the living " + species + " after walking to the animal; worker="
                        + f.v.position() + " animal=" + animal.position())).thenSucceed();
    }
'''
methods = []
for role in ('BUTCHER', 'BREEDER'):
    entries = re.search(fr'List<Species> {role} = List\.of\(([^;]+)\);', source.read_text())[1]
    for species in re.findall(r'Species\.(\w+)', entries):
        name = f'audit_final_species_{role.lower()}_{species.lower()}'
        methods.append(f'''
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=400, environment="residenciasaldeoes:batch/{name}")
    public static void {name}(GameTestHelper h) {{
        auditHerdIntake(h, Profession.{role}, HerdQuotas.Species.{species});
    }}
''')
text = fixture.read_text()
file.write_text(text[:text.rindex('}')] + helper + ''.join(methods) + '}\n')
print(f'{len(methods)} per-species scenarios')
