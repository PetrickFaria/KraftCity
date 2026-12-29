from pathlib import Path
import json

java = Path('src/main/java/br/com/residenciasaldeoes')
assets = Path('src/main/resources/assets/residenciasaldeoes')
registry = (java/'ResidenciasDosAldeoes.java').read_text()
block = (java/'block/EmeraldChestBlock.java').read_text()
entity = (java/'block/EmeraldChestBlockEntity.java').read_text()
menu = (java/'menu/EmeraldChestMenu.java').read_text()
anchor = (java/'block/ResidentialAnchorBlockEntity.java').read_text()
events = (java/'VillagerResidenceEvents.java').read_text()

for registry_name in ('ITEMS', 'BLOCKS', 'BLOCK_ENTITIES'):
    assert f'{registry_name}.register("emerald_chest"' in registry
assert 'extends BaseEntityBlock' in block and 'converter.process()' in block
assert 'implements WorldlyContainer' in entity and 'WorldlyContainerWrapper(chest, side)' in registry
assert 'COST = 1_000' in entity and entity.index('if (!canOutput()) return;') < entity.index('fragments += consumed')
assert 'ContainerHelper.loadAllItems(input, legacy)' in entity and 'recoverLegacy(Player player)' in entity
assert 'player.getInventory().placeItemBackInInventory(stack)' in entity
assert 'int accumulated()' in menu and menu.count('new Slot(converter,') == 2
assert 'takeAvailableFragments(int maxFragments)' in anchor and 'restoreFragments(' in anchor
assert 'pending_emerald_collections' in (java/'data/ResidenceData.java').read_text()
assert 'villager.getNavigation().moveTo' in events and 'insertFragments(stack)' in events

item = json.loads((assets/'models/item/emerald_chest.json').read_text())
assert item['parent'] == 'residenciasaldeoes:block/emerald_chest'
assert json.loads((assets/'lang/pt_br.json').read_text())['block.residenciasaldeoes.emerald_chest'] == 'Conversor Esmerálico'
print('Converter registry, migration, sided slots, progress, visuals and courier integration checked.')
