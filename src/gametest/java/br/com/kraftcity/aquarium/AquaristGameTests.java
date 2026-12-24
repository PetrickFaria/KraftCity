package br.com.kraftcity.aquarium;

import br.com.kraftcity.test.ForgeFixtures;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.LevelPaymentMenu;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.SubscribeEvent;

public final class AquaristGameTests {
    private record Fixture(ServerLevel level, EmploymentData.Station post, Villager worker, ServerPlayer player) {}

    private static void check(boolean value, String description) {
        if (!value) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(description), 0);
    }

    private static Fixture fixture(GameTestHelper h) {
        return fixture(h, 0);
    }

    private static Fixture fixture(GameTestHelper h, int elevation) {
        var post=h.absolutePos(new BlockPos(6,2+elevation,6));
        return fixture(h,post,post.offset(-4,0,-4));
    }

    private static Fixture fixture(GameTestHelper h, BlockPos post, BlockPos home) {
        return fixture(h,post,home,h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,h.relativePos(post.above())));
    }

    private static Fixture fixture(GameTestHelper h, BlockPos post, BlockPos home, Villager worker) {
        var level=h.getLevel();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
        level.setWeatherParameters(12000,0,false,false);
        level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        var player=br.com.kraftcity.test.ForgeFixtures.survivalPlayer(level,new GameProfile(UUID.randomUUID(),"Aquarium"));
        player.setPos(Vec3.atBottomCenterOf(post.north(2).above()));
        worker.setNoAi(true);
        worker.setPersistenceRequired();
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Aquarist fixture housing");
        level.setBlockAndUpdate(post,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,10));
        var hire=Employment.hire(player,station,worker.getUUID(),Profession.AQUARIST);
        check(hire.equals("ok"),"Aquarist hire or price: "+hire);
        check(station.getItem(EmploymentData.PAYMENT).isEmpty()
                && level.getBlockState(post).is(WorkModule.PROFESSIONAL.get(Profession.AQUARIST).get()),"Professional block conversion");
        return new Fixture(level,station,worker,player);
    }

    private static void tank(Fixture f,int height) {
        var post=f.post.pos;
        for (var pos : BlockPos.betweenClosed(post.offset(-2,0,-2),post.offset(2,height,2))) {
            if (pos.equals(post)) continue;
            int x=Math.abs(pos.getX()-post.getX()), z=Math.abs(pos.getZ()-post.getZ());
            if (x==2 || z==2 || pos.getY()==post.getY()) f.level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            else f.level.setBlockAndUpdate(pos,Blocks.WATER.defaultBlockState());
        }
        f.worker.setPos(Vec3.atBottomCenterOf(post.above()));
    }

    private static Mob link(Fixture f,int slot,AquaticSpecies species) {
        f.post.setItem(slot,new ItemStack(species.bucket()));
        AquaristWork.maintain(f.level,f.post,f.worker);
        var linked=AquariumAnimals.linked(f.level,f.post,AquariumAnimals.link(f.post,slot));
        check(linked!=null && linked.getType()==species.type && AquariumBuckets.represents(f.post.getItem(slot),linked.getUUID()),"Could not stock "+species);
        return linked;
    }

    private static void progress(Fixture f,int level,long experience) {
        WorkforceData.get(f.level).setProgress(f.worker.getUUID(),Profession.AQUARIST.id(),level,experience);
    }

    private static long experience(Fixture f) {
        return WorkforceData.get(f.level).progress(f.worker.getUUID(),Profession.AQUARIST.id()).xp();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_transaction",maxTicks=80)
    public static void aquarium_preserves_buckets_variants_and_slots(GameTestHelper h) {
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(139264,0,139264));
        area.whenReady(h,()->exerciseBucketTransaction(h,area));
    }

    private static void exerciseBucketTransaction(GameTestHelper h,br.com.kraftcity.test.IsolatedGameTestArea area) {
        var post=h.absolutePos(new BlockPos(6,2,6)).offset(area.offset);
        var worker=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(6,3,6),area.offset);
        worker.setAge(0);
        worker.setVillagerData(worker.getVillagerData().withProfession(worker.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE));
        var f=fixture(h,post,post.offset(-4,0,-4),worker);
        var menu=new WorkMenu(3,f.player.getInventory(),f.post,false,null);
        check(menu.aquaristCapacity()==3 && menu.getSlot(2).isActive() && !menu.getSlot(3).isActive(),"Lv1 slots");
        check(menu.getSlot(AquaristWork.KELP).mayPlace(new ItemStack(Items.KELP))
                && !menu.getSlot(AquaristWork.KELP).mayPlace(new ItemStack(Items.SEAGRASS))
                && !menu.getSlot(0).mayPlace(new ItemStack(Items.MILK_BUCKET)),"Slot filters");
        var fish=new ItemStack(Items.TROPICAL_FISH_BUCKET);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA, fish, data -> data.putInt("BucketVariantTag", 65536));
        f.post.setItem(0,fish);
        check(AquariumWater.scan(f.level,f.worker,f.post.pos)==null,"Dry post accepted");
        AquaristWork.maintain(f.level,f.post,f.worker);
        check(f.post.getItem(0).is(Items.TROPICAL_FISH_BUCKET) && !AquariumStock.linked(f.post,0),
                "Dry tank consumed a bucket");
        tank(f,3);
        AquaristWork.maintain(f.level,f.post,f.worker);
        var linked=(net.minecraft.world.entity.animal.fish.TropicalFish) AquariumAnimals.linked(f.level,f.post,AquariumAnimals.link(f.post,0));
        check(linked!=null && ForgeFixtures.saveEntity(linked).getIntOr("Variant", -1)==65536 && linked.isPersistenceRequired(),
            "Variant or persistence lost: fish="+(linked==null?"absent":ForgeFixtures.saveEntity(linked).getIntOr("Variant", -1)+"/"+linked.isPersistenceRequired())
                +", slot="+f.post.getItem(0)+", status="+AquaristWork.state(f.post).getStringOr("status", ""));
        check(!menu.getSlot(0).mayPlace(fish),"Accepted second animal in a linked slot");
        var axolotl=link(f,1,AquaticSpecies.AXOLOTL);
        check(!axolotl.canAttack(linked) && AquariumAnimals.protects(axolotl,linked),"Axolotl targets its companion");
        check(f.post.getItem(16).isEmpty() && menu.slots.size()==52,"Stocking generated additional buckets");
        var originalId=axolotl.getUUID();
        long xp=experience(f);
        menu.clicked(1,0,ClickType.PICKUP,f.player);
        check(menu.getCarried().is(Items.AXOLOTL_BUCKET) && !AquariumBuckets.isBound(menu.getCarried())
                && f.post.getItem(1).isEmpty() && f.level.getEntity(originalId)==null && experience(f)==xp,
                "Normal collection lost the filled bucket, animal identity or progress");
        var duplicate=menu.getCarried().copy();
        menu.clicked(2,0,ClickType.PICKUP,f.player);
        check(menu.getCarried().isEmpty() && AquariumStock.linked(f.post,2)
                && originalId.equals(AquariumAnimals.link(f.post,2).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && !AquariumBuckets.canEmpty(f.level,duplicate),"Reinsertion duplicated or changed the animal");
        int[] capacities={3,5,7,9,15};
        for(int rank=1;rank<=5;rank++){
            progress(f,rank,0);
            check(menu.aquaristCapacity()==capacities[rank-1]
                    && menu.getSlot(capacities[rank-1]-1).isActive(),"Dynamic capacity at rank "+rank);
        }
        check(AquariumAnimals.display(f.level,f.post,0)==1,"Promotion cleared an existing bond");
        area.release();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_pufferfish_contact",maxTicks=80)
    public static void linked_pufferfish_cannot_hurt_or_poison_its_caretaker_player_or_companion(GameTestHelper h){
        var f=fixture(h);
        tank(f,3);
        var puffer=(net.minecraft.world.entity.animal.fish.Pufferfish)link(f,0,AquaticSpecies.PUFFERFISH);
        var companion=link(f,1,AquaticSpecies.AXOLOTL);
        puffer.setPuffState(2);
        var poison=net.minecraft.world.effect.MobEffects.POISON;
        for(var target:java.util.List.of(f.worker,companion,f.player)){
            var health=target.getHealth();
            check(!target.hurtServer((net.minecraft.server.level.ServerLevel) target.level(), puffer.damageSources().mobAttack(puffer),3)
                &&target.getHealth()==health,"Linked pufferfish hurt a protected target");
            check(!target.addEffect(new net.minecraft.world.effect.MobEffectInstance(poison,60),puffer)
                &&!target.hasEffect(poison),"Linked pufferfish poisoned a protected target");
        }
        puffer.playerTouch(f.player);
        check(!f.player.hasEffect(poison)&&f.player.getHealth()==f.player.getMaxHealth(),
                "Vanilla contact harmed a player");
        var wild=net.minecraft.world.entity.EntityType.PUFFERFISH.create(f.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        check(f.worker.hurtServer((net.minecraft.server.level.ServerLevel) f.worker.level(), wild.damageSources().mobAttack(wild),1)
            &&f.worker.addEffect(new net.minecraft.world.effect.MobEffectInstance(poison,60),wild),
            "Wild pufferfish were accidentally made harmless");
        var link=AquariumAnimals.link(f.post,0);
        link.store("animal", net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
        check(!AquariumAnimals.protects(puffer,f.worker),"Protection persisted after the bond was invalidated");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_extended_buckets",maxTicks=120)
    public static void aquarium_round_trips_cod_salmon_pufferfish_and_tadpole(GameTestHelper h) {
        var f=fixture(h);
        tank(f,4);
        progress(f,2,0);
        var menu=new WorkMenu(3,f.player.getInventory(),f.post,false,null);
        var items=java.util.List.of(Items.COD_BUCKET,Items.SALMON_BUCKET,Items.PUFFERFISH_BUCKET,Items.TADPOLE_BUCKET);
        var types=java.util.List.of(net.minecraft.world.entity.EntityType.COD,net.minecraft.world.entity.EntityType.SALMON,net.minecraft.world.entity.EntityType.PUFFERFISH,net.minecraft.world.entity.EntityType.TADPOLE);
        var lookalike = new ItemStack(Items.STICK);
        lookalike.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Fish Bucket"));
        check(!menu.getSlot(0).mayPlace(new ItemStack(Items.WATER_BUCKET))
                && !menu.getSlot(0).mayPlace(lookalike),
                "A water bucket or lookalike was accepted as an animal");
        for(int slot=0;slot<items.size();slot++){
            var input=new ItemStack(items.get(slot));
            input.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Peixe "+slot));
            int marker = 100 + slot;
            br.com.kraftcity.persistence.ItemMetadata.update(input, data -> data.putInt("CustomBucketMarker", marker));
            if(input.is(Items.TADPOLE_BUCKET))net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA, input, data -> data.putInt("Age", 1234));
            menu.setCarried(input);
            check(menu.getSlot(slot).mayPlace(input),"Rejected "+items.get(slot));
            menu.clicked(slot,0,ClickType.PICKUP,f.player);
            var bond=AquariumAnimals.link(f.post,slot);
            var animal=AquariumAnimals.linked(f.level,f.post,bond);
            check(animal!=null&&animal.getType()==types.get(slot)&&animal.isPersistenceRequired()
                    &&AquariumBuckets.represents(f.post.getItem(slot),animal.getUUID())
                    &&AquariumAnimals.displayLiving(AquariumAnimals.display(f.level,f.post,slot)),"Failed live link for "+items.get(slot));
            var restored=EmploymentData.load(EmploymentData.get(f.level).save(new CompoundTag())).station(f.post.id);
            check(AquariumAnimals.link(restored,slot).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(animal.getUUID())
                    && AquariumBuckets.isBound(restored.getItem(slot)),"The save lost the extended bucket bond");
            menu.clicked(slot,0,ClickType.PICKUP,f.player);
            var held=menu.getCarried();
            check(held.is(items.get(slot))&&br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(held).getIntOr("CustomBucketMarker", 0)==100+slot
                    &&held.getHoverName().getString().equals("Peixe "+slot)&&f.level.getEntity(animal.getUUID())==null,
                    "Return lost data or left a duplicate for "+items.get(slot));
            if(held.is(Items.TADPOLE_BUCKET))check(held.getOrDefault(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getIntOr("Age", 0)==1234,"Tadpole age was lost");
            var copy=held.copy();
            menu.clicked(slot,0,ClickType.PICKUP,f.player);
            check(AquariumAnimals.link(f.post,slot).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(animal.getUUID())
                    &&!AquariumBuckets.canEmpty(f.level,copy),"Reinsertion duplicated the aquatic animal");
            if(items.get(slot)==Items.TADPOLE_BUCKET){
                AquariumAnimals.linked(f.level,f.post,AquariumAnimals.link(f.post,slot)).remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                menu.clicked(slot,0,ClickType.PICKUP,f.player);
                check(menu.getCarried().isEmpty()&&AquariumStock.linked(f.post,slot)&&AquariumBuckets.isBound(f.post.getItem(slot)),
                        "An unloaded tadpole lost its receipt or returned a duplicate bucket");
            }
        }
        check(!AquaristWork.canQueue(f.level,f.post,AquaticSpecies.COD),"A single cod qualified for breeding");
        var next=link(f,4,AquaticSpecies.COD);
        f.post.setItem(AquaristWork.KELP,new ItemStack(Items.KELP));
        check(AquaristWork.adjustQueue(f.level,f.post,AquaticSpecies.COD,1),"Two cod did not enable their queue");
        AquaristWork.maintain(f.level,f.post,f.worker);
        check(f.post.getItem(AquaristWork.KELP).isEmpty()&&AquaristWork.pending(f.post,AquaticSpecies.COD)==0
                &&AquariumAnimals.link(f.post,4).read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(next.getUUID()),"Cod breeding changed the parents or failed to debit exactly one kelp");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_transaction",maxTicks=80)
    public static void aquarium_transfers_and_migrates_real_inventory_receipts(GameTestHelper h) {
        var f=fixture(h);
        tank(f,4);
        var axolotl=link(f,0,AquaticSpecies.AXOLOTL);
        var id=axolotl.getUUID();
        axolotl.setHealth(6);
        f.post.setItem(0,ItemStack.EMPTY);
        f.post.setItem(16,new ItemStack(Items.BUCKET,2));
        var menu=new WorkMenu(3,f.player.getInventory(),f.post,false,null);
        AquariumStock.prepare(f.level,f.post);
        var oldBuckets=f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                AquariumAnimals.territory(f.post.pos),e->e.getItem().is(Items.BUCKET));
        check(f.level.getEntity(id)==axolotl && AquariumBuckets.represents(f.post.getItem(0),id)
                && f.post.getItem(16).isEmpty() && oldBuckets.stream().mapToInt(e->e.getItem().getCount()).sum()==2,
                "Legacy migration respawned the animal or duplicated the returned containers");
        check(!((BucketItem)f.post.getItem(0).getItem()).emptyContents((net.minecraft.world.entity.LivingEntity) f.player,f.level,f.post.pos.above(),null,f.post.getItem(0)),
                "The occupied slot's receipt can be deployed");
        var playerInventory=f.player.getInventory();
        for(int index=0;index<playerInventory.getNonEquipmentItems().size();index++)playerInventory.setItem(index,new ItemStack(Items.STONE,64));
        menu.clicked(0,0,ClickType.QUICK_MOVE,f.player);
        check(f.level.getEntity(id)==axolotl&&AquariumStock.linked(f.post,0),"Full inventory captured the animal anyway");
        menu.setCarried(new ItemStack(Items.DIRT));
        menu.clicked(0,0,ClickType.PICKUP,f.player);
        check(menu.getCarried().is(Items.DIRT)&&f.level.getEntity(id)==axolotl,"Invalid swap displaced the animal");
        menu.setCarried(ItemStack.EMPTY);
        playerInventory.setItem(0,ItemStack.EMPTY);
        menu.clicked(0,0,ClickType.QUICK_MOVE,f.player);
        var collected=playerInventory.getItem(0);
        check(collected.is(Items.AXOLOTL_BUCKET) && collected.get(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA).copyTag().getFloatOr("Health", 0F)==6
                && f.post.getItem(0).isEmpty() && f.level.getEntity(id)==null,"Shift transfer lost the animal's health or left a copy");
        menu.setCarried(collected);
        playerInventory.setItem(0,ItemStack.EMPTY);
        // Drag visits two slots, but there is one item to place and one animal to spawn.
        menu.clicked(-999,0,ClickType.QUICK_CRAFT,f.player);
        menu.clicked(0,1,ClickType.QUICK_CRAFT,f.player);
        menu.clicked(1,1,ClickType.QUICK_CRAFT,f.player);
        menu.clicked(-999,2,ClickType.QUICK_CRAFT,f.player);
        check(menu.getCarried().isEmpty() && AquariumStock.linked(f.post,0)!=AquariumStock.linked(f.post,1)
                && f.level.getEntity(id)!=null,"Dragging did not preserve a unique bond");
        int filled=AquariumStock.linked(f.post,0)?0:1;
        menu.setCarried(new ItemStack(Items.TROPICAL_FISH_BUCKET));
        menu.clicked(filled,0,ClickType.PICKUP,f.player);
        check(menu.getCarried().is(Items.AXOLOTL_BUCKET) && f.level.getEntity(id)==null
                && AquariumAnimals.link(f.post,filled).getIntOr("species", 0)==AquaticSpecies.TROPICAL_FISH.ordinal(),
                "Direct swap failed to collect the previous animal and bind the replacement");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_water_boundary",maxTicks=40)
    public static void aquarium_vanilla_step_cannot_climb_out_of_the_water(GameTestHelper h) {
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,new BlockPos(140288,0,139264));
        area.whenReady(h,()->{
            var post=h.absolutePos(new BlockPos(6,2,6)).offset(area.offset);
            var worker=br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h,new BlockPos(6,3,6),area.offset);
            var f=fixture(h,post,post.offset(-4,0,-4),worker);
            tank(f,3);
            var fish=link(f,0,AquaticSpecies.TROPICAL_FISH);
            var position=new Vec3(f.post.pos.getX()+1.72,f.post.pos.getY()+3.81,f.post.pos.getZ()+.5);
            check(AquariumWater.inWater(f.level,position),"Boundary fixture starts outside the water");
            var motion=new Vec3(.24,0,0);
            var wild=net.minecraft.world.entity.EntityType.TROPICAL_FISH.create(f.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            wild.setPos(position);
            wild.setOnGround(true);
            wild.move(MoverType.SELF,motion);
            check(!AquariumWater.inWater(f.level,wild.position()),"Aquarium boundary affected an unlinked fish");
            fish.setPos(position);
            fish.setOnGround(true);
            fish.move(MoverType.SELF,motion);
            check(AquariumWater.inWater(f.level,fish.position()),"Vanilla collision pushed a linked fish onto the rim: "+fish.position());
            area.release();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_breeding",maxTicks=80)
    public static void aquarium_authorizes_each_species_and_spawns_only_one_per_alga(GameTestHelper h) {
        var f=fixture(h);
        tank(f,5);
        progress(f,5,0);
        var speciesList = java.util.Arrays.stream(AquaticSpecies.values())
                .filter(species -> species != AquaticSpecies.NAUTILUS).toArray(AquaticSpecies[]::new);
        int slot=0;
        for(var species:speciesList){
            link(f,slot++,species);
            check(!AquaristWork.canQueue(f.level,f.post,species),"Single animal enabled reproduction");
            link(f,slot++,species);
            check(AquaristWork.canQueue(f.level,f.post,species),"Adult pair did not enable reproduction");
            for(int click=0;click<5;click++)check(AquaristWork.adjustQueue(f.level,f.post,species,1),"Could not queue birth");
            check(AquaristWork.pending(f.post,species)==5,"Queue did not reach five");
            check(AquaristWork.adjustQueue(f.level,f.post,species,-1)&&AquaristWork.pending(f.post,species)==4,
                    "Queue decrement affected the wrong species");
        }
        AquaristWork.maintain(f.level,f.post,f.worker);
        check(AquaristWork.status(f.post).equals("Reprodução aguarda alga marinha."),"Missing breeding kelp status");
        for(var species:speciesList)check(AquaristWork.pending(f.post,species)==4,"Missing kelp reduced a queue");
        int initialKelp=speciesList.length+5;
        f.post.setItem(AquaristWork.KELP,new ItemStack(Items.KELP,initialKelp));
        for(int operation=0;operation<speciesList.length+1;operation++)AquaristWork.maintain(f.level,f.post,f.worker);
        check(f.post.getItem(AquaristWork.KELP).getCount()==initialKelp-speciesList.length
                && AquariumAnimals.caredFor(f.level,f.post)==slot,
                "Cooldown or the offspring changed the number of paid births or links");
        for(var species:speciesList){
            check(AquaristWork.pending(f.post,species)==3,"Reproduction affected another species");
            var children=f.level.getEntitiesOfClass(Mob.class,AquariumAnimals.territory(f.post.pos),
                    animal -> animal.getType()==species.type && animal.getPersistentData().contains("KraftCityAquariumBirthPost"));
            check(children.size()==1 && children.get(0).isPersistenceRequired(),"Incorrect newborn for "+species);
            if(species==AquaticSpecies.AXOLOTL)check(children.get(0).isBaby(),"Axolotl reproduction did not produce a baby");
            children.get(0).remove(Entity.RemovalReason.KILLED);
        }
        check(experience(f)==0 && AquariumAnimals.caredFor(f.level,f.post)==slot,"Unlinked births affected career progress");
        var restored=EmploymentData.load(EmploymentData.get(f.level).save(new CompoundTag())).station(f.post.id);
        for(var species:speciesList){
            check(AquaristWork.pending(restored,species)==3
                    && AquaristWork.state(restored).getCompoundOrEmpty("next_birth").getLongOr(species.key, 0L)>f.level.getGameTime(),
                    "Queue or cooldown lost in world data");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_breeding",maxTicks=80)
    public static void aquarium_breeds_while_an_unplaced_bucket_waits(GameTestHelper h) {
        var f=fixture(h);
        tank(f,5);
        var left=link(f,0,AquaticSpecies.AXOLOTL);
        var right=link(f,1,AquaticSpecies.AXOLOTL);
        var base=f.post.pos;
        left.setPos(Vec3.atBottomCenterOf(base.west().above(4)));
        right.setPos(Vec3.atBottomCenterOf(base.east().above(4)));
        f.worker.setPos(Vec3.atBottomCenterOf(base.west(2).above(6)));
        for(var cell:BlockPos.betweenClosed(base.offset(-1,1,-1),base.offset(1,3,1)))
            f.level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());

        var waiting=new ItemStack(AquariumBuckets.SQUID.get());
        f.post.setItem(2,waiting);
        f.post.setItem(AquaristWork.KELP,new ItemStack(Items.KELP));
        check(AquaristWork.adjustQueue(f.level,f.post,AquaticSpecies.AXOLOTL,1),"Could not queue an axolotl");
        AquaristWork.maintain(f.level,f.post,f.worker);
        check(f.post.getItem(2)==waiting&&!AquariumStock.linked(f.post,2),"Unplaced squid bucket changed");
        check(AquaristWork.pending(f.post,AquaticSpecies.AXOLOTL)==0
                && f.post.getItem(AquaristWork.KELP).isEmpty(),"Unplaced squid blocked a permitted axolotl birth");
        var children=f.level.getEntitiesOfClass(Axolotl.class,AquariumAnimals.territory(base),animal->{
            var data=animal.getPersistentData();
            return data.read("KraftCityAquariumBirthPost", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    && data.read("KraftCityAquariumBirthPost", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(f.post.id);
        });
        check(children.size()==1 && children.get(0).isBaby(),"Expected one axolotl from this station");
        children.get(0).discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_care",maxTicks=80)
    public static void aquarium_care_days_and_deaths_use_only_live_bonds(GameTestHelper h) {
        var f=fixture(h);
        tank(f,3);
        var first=link(f,0,AquaticSpecies.AXOLOTL);
        AquaristWork.advanceCare(f.level,f.post,f.worker);
        long one=experience(f);
        var second=link(f,1,AquaticSpecies.AXOLOTL);
        AquaristWork.advanceCare(f.level,f.post,f.worker);
        check(one>0 && experience(f)==one*3,"Expected proportional XP without kelp");
        var third=link(f,2,AquaticSpecies.TROPICAL_FISH);
        progress(f,1,0);
        for(int tick=0;tick<64999;tick++)AquaristWork.advanceCare(f.level,f.post,f.worker);
        var data=WorkforceData.get(f.level);
        var payment=checkout(f);
        check(data.progress(f.worker.getUUID(),Profession.AQUARIST.id()).level()==1
                &&payment.stillValid(f.player),"Care advanced early or the manual menu still required XP");
        AquaristWork.advanceCare(f.level,f.post,f.worker);
        check(experience(f)==AquaristWork.experienceGoal(1)
                &&data.progress(f.worker.getUUID(),Profession.AQUARIST.id()).level()==2
                &&!payment.stillValid(f.player),"Five days did not advance once and invalidate the old payment");
        long floor=AquaristWork.experienceGoal(1);
        progress(f,2,floor+80);
        check(AquaristWork.adjustQueue(f.level,f.post,AquaticSpecies.AXOLOTL,1),"Expected breeding pair");
        first.remove(Entity.RemovalReason.KILLED);
        check(experience(f)==floor+40&&!AquaristWork.canQueue(f.level,f.post,AquaticSpecies.AXOLOTL)
                &&AquaristWork.pending(f.post,AquaticSpecies.AXOLOTL)==1,"Death reset progression or queue");
        second.remove(Entity.RemovalReason.KILLED);
        check(experience(f)==floor+20&&AquariumAnimals.display(f.level,f.post,1)==10
                &&f.post.getItem(1).isEmpty(),"Second death left a live bucket or repeated the penalty");
        third.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var menu=new WorkMenu(3,f.player.getInventory(),f.post,false,null);
        menu.clicked(2,0,ClickType.PICKUP,f.player);
        check(experience(f)==floor+20&&AquariumAnimals.display(f.level,f.post,2)==5
                &&menu.getCarried().isEmpty()&&AquariumBuckets.isBound(f.post.getItem(2)),
                "Chunk unloading was treated as a capture or death");
        Employment.release(f.level,f.worker.getUUID());
        check(AquaristWork.pending(f.post,AquaticSpecies.AXOLOTL)==0 && f.post.worker==null,"Release left breeding orders");
        h.succeed();
    }

    private static LevelPaymentMenu checkout(Fixture f) {
        var data=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        data.writeUUID(f.post.id);
        data.writeUUID(f.worker.getUUID());
        data.writeEnum(Profession.AQUARIST);
        data.writeVarInt(1);
        data.writeLong(Employment.epoch(f.post));
        data.writeUtf("Aquarista");
        try { return new LevelPaymentMenu(4,f.player.getInventory(),data); }
        finally { data.release(); }
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_squid_capture",maxTicks=100)
    public static void aquarium_captures_releases_and_rejects_reused_squid_buckets(GameTestHelper h) {
        var f=fixture(h);
        tank(f,4);
        int slot=0;
        for(var species:new AquaticSpecies[]{AquaticSpecies.SQUID,AquaticSpecies.GLOW_SQUID}){
            var original=species.type.create(f.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            original.setPos(Vec3.atBottomCenterOf(f.post.pos.north().above()));
            original.setCustomName(net.minecraft.network.chat.Component.literal(species.label));
            check(f.level.addFreshEntity(original),"Squid fixture refused spawn");
            f.player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.WATER_BUCKET));
            check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteractSpecific(f.player,InteractionHand.MAIN_HAND,original, net.minecraft.world.phys.Vec3.ZERO)).isCanceled(),
                    "Water bucket capture was not recognized");
            var bucket=f.player.getMainHandItem();
            check(bucket.is(species.bucket()) && original.isRemoved(),"Capture duplicated or changed species");
            var dry=f.post.pos.east(3+slot).above();
            f.level.setBlockAndUpdate(dry,Blocks.AIR.defaultBlockState());
            check(((BucketItem)bucket.getItem()).emptyContents((net.minecraft.world.entity.LivingEntity) f.player,f.level,dry,null,bucket)
                    &&f.level.getFluidState(dry).is(FluidTags.WATER),"Squid bucket failed to place water and release the animal");
            var released=f.level.getEntity(original.getUUID());
            check(released!=null&&released.blockPosition().equals(dry),"Standalone release did not preserve identity");
            f.player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.WATER_BUCKET));
            check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteractSpecific(f.player,InteractionHand.MAIN_HAND,released, net.minecraft.world.phys.Vec3.ZERO)).isCanceled(),
                    "Could not capture the released squid again");
            bucket=f.player.getMainHandItem();
            int input=slot++;
            f.post.setItem(input,bucket.copy());
            var veto=new SpawnVeto(original.getUUID());
            var spawnListener = br.com.kraftcity.test.ForgeFixtures.veto(EntityJoinLevelEvent.class, veto::joining);
            try { AquaristWork.maintain(f.level,f.post,f.worker); }
            finally { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(spawnListener); }
            check(f.post.getItem(input).is(species.bucket())&&f.level.getEntity(original.getUUID())==null,
                    "Rejected spawn lost the bucket or left a squid");
            AquaristWork.maintain(f.level,f.post,f.worker);
            var linked=f.level.getEntity(original.getUUID());
            check(linked!=null&&linked.hasCustomName()&&linked.getType()==original.getType()
                    &&AquariumBuckets.represents(f.post.getItem(input),original.getUUID()),"Aquarist did not recover squid identity");
            check(!((BucketItem)bucket.getItem()).emptyContents((net.minecraft.world.entity.LivingEntity) f.player,f.level,f.post.pos.south().above(),null,bucket),
                    "Copied capture token spawned a second animal");
        }
        check(f.post.getItem(16).isEmpty(),"Stocking squid generated additional buckets");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_nautilus",maxTicks=100)
    public static void nautilus_bucket_retains_ownership_age_and_identity_through_storage(GameTestHelper h) {
        var f = fixture(h);
        tank(f, 4);
        var nautilus = net.minecraft.world.entity.EntityType.NAUTILUS.create(f.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        nautilus.setPos(Vec3.atBottomCenterOf(f.post.pos.north().above()));
        nautilus.setCustomName(net.minecraft.network.chat.Component.literal("Náutilo do viveiro"));
        nautilus.setOwnerReference(net.minecraft.world.entity.EntityReference.of(f.player));
        nautilus.setTame(true, true);
        nautilus.setAge(-1000);
        check(f.level.addFreshEntity(nautilus), "Nautilus fixture refused spawn");
        f.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteractSpecific(
                f.player, InteractionHand.MAIN_HAND, nautilus, Vec3.ZERO)).isCanceled(), "Nautilus capture failed");
        var encoded = br.com.kraftcity.persistence.ItemStackNbt.write(f.player.getMainHandItem());
        var bucket = br.com.kraftcity.persistence.ItemStackNbt.read(encoded);
        check(bucket.is(AquariumBuckets.NAUTILUS.get()) && nautilus.isRemoved(), "Capture changed the species or left a duplicate");
        f.post.setItem(0, bucket.copy());
        AquaristWork.maintain(f.level, f.post, f.worker);
        check(f.level.getEntity(nautilus.getUUID()) instanceof net.minecraft.world.entity.animal.nautilus.Nautilus released
                && released.getOwnerReference() != null && released.getOwnerReference().matches(f.player)
                && released.isBaby() && released.getAge() == -1000
                && nautilus.getCustomName().equals(released.getCustomName()), "Aquarist lost nautilus state on release: "
                + AquaristWork.state(f.post).getStringOr("status", "") + ", entity=" + f.level.getEntity(nautilus.getUUID()));
        check(!((BucketItem) bucket.getItem()).emptyContents(f.player, f.level, f.post.pos.south().above(), null, bucket),
                "The same persisted token could be released twice");
        var recaptured = new java.util.ArrayList<ItemStack>();
        check(AquariumStock.collect(f.level, f.post, 0, recaptured::add) && recaptured.size() == 1
                && recaptured.getFirst().is(AquariumBuckets.NAUTILUS.get()) && f.level.getEntity(nautilus.getUUID()) == null,
                "Aquarist failed to recollect the stocked nautilus");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_nautilus_breeding",maxTicks=100)
    public static void nautilus_pair_uses_two_real_fish_and_preserves_the_owner(GameTestHelper h) {
        var f = fixture(h);
        tank(f, 4);
        var species = AquaticSpecies.NAUTILUS;
        var first = (net.minecraft.world.entity.animal.nautilus.Nautilus) link(f, 0, species);
        var second = (net.minecraft.world.entity.animal.nautilus.Nautilus) link(f, 1, species);
        check(!AquaristWork.canQueue(f.level, f.post, species), "Wild nautiluses allowed a captive birth");
        for (var parent : java.util.List.of(first, second)) {
            parent.setOwnerReference(net.minecraft.world.entity.EntityReference.of(f.player));
            parent.setTame(true, true);
        }
        check(AquaristWork.adjustQueue(f.level, f.post, species, 1), "Tame nautilus pair did not enable breeding");
        f.post.setItem(AquaristWork.KELP, new ItemStack(Items.KELP, 2));
        AquaristWork.maintain(f.level, f.post, f.worker);
        check(AquaristWork.pending(f.post, species) == 1 && f.post.getItem(AquaristWork.KELP).getCount() == 2,
                "Kelp was consumed or incorrectly triggered a nautilus birth");
        f.post.setItem(AquaristWork.KELP, new ItemStack(Items.PUFFERFISH, 3));
        AquaristWork.maintain(f.level, f.post, f.worker);
        var newborn = f.level.getEntitiesOfClass(net.minecraft.world.entity.animal.nautilus.Nautilus.class,
                AquariumAnimals.territory(f.post.pos), Mob::isBaby);
        check(AquaristWork.pending(f.post, species) == 0 && f.post.getItem(AquaristWork.KELP).getCount() == 1
                && newborn.size() == 1 && newborn.getFirst().getOwnerReference().matches(f.player),
                "Nautilus birth failed, consumed the wrong quantity, or lost the parents' owner");
        h.succeed();
    }

    public record SpawnVeto(UUID identity) {
        public boolean joining(EntityJoinLevelEvent event) {
            return event.getEntity().getUUID().equals(identity);
        }
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_water_access",maxTicks=250)
    public static void aquarium_uses_flowing_water_and_enters_from_the_bank(GameTestHelper h) {
        var area = new br.com.kraftcity.test.IsolatedGameTestArea(h, new BlockPos(147456, 0, 139264));
        area.whenReady(h, () -> {
            var post = h.absolutePos(new BlockPos(6, 2, 6)).offset(area.offset);
            var worker = br.com.kraftcity.test.IsolatedGameTestArea.spawnVillager(h, new BlockPos(6, 3, 6), area.offset);
            var f = fixture(h, post, post.offset(-4, 0, -4), worker);
            tank(f, 26);
            var overLimit = AquariumWater.scan(f.level, f.worker, f.post.pos);
            check(overLimit != null && overLimit.surfaces().isEmpty(), "A surface above 25 blocks was accepted");
            for (var cell : BlockPos.betweenClosed(post.offset(-2, 4, -2), post.offset(2, 27, 2)))
                f.level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            for (var cell : BlockPos.betweenClosed(post.offset(-1, 1, -1), post.offset(1, 2, 1)))
                f.level.setBlockAndUpdate(cell, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8));
            var pool = AquariumWater.scan(f.level, f.worker, post);
            check(pool != null && !pool.surfaces().isEmpty() && !f.level.getFluidState(post.above()).isSource(),
                    "The working pool demanded water sources in every submerged cell");
            f.worker.setPos(Vec3.atBottomCenterOf(post.east(2).above(4)));
            f.worker.setNoAi(false);
            h.succeedWhen(() -> {
                check(f.worker.isEyeInFluid(FluidTags.WATER) && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0) > 0,
                        "Worker did not walk into the pool from its rim: " + f.worker.position() + " " + AquaristWork.status(f.post));
                f.worker.discard();
                area.release();
            });
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_wide_approach",maxTicks=720)
    public static void aquarium_crosses_a_wide_surface_from_the_actual_staircase(GameTestHelper h) {
        var post=h.absolutePos(new BlockPos(6,2,6));
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(post.offset(-8,0,-6),post.offset(8,0,18));
        area.whenReady(h,()->exerciseWideStaircase(h,post,area));
    }

    private static void exerciseWideStaircase(GameTestHelper h,BlockPos post,br.com.kraftcity.test.IsolatedGameTestArea area) {
        var home=post.offset(6,0,16);
        var f=fixture(h,post,home);
        for(var floor:BlockPos.betweenClosed(post.offset(-8,0,6),post.offset(8,0,18)))
            if(!floor.equals(home))f.level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for(var cell:BlockPos.betweenClosed(post.offset(-6,0,-6),post.offset(6,9,6))){
            if(cell.equals(post))continue;
            int height=cell.getY()-post.getY();
            boolean wall=Math.abs(cell.getX()-post.getX())==6||Math.abs(cell.getZ()-post.getZ())==6;
            var fill=wall||height==0?Blocks.OAK_PLANKS.defaultBlockState():Blocks.WATER.defaultBlockState()
                    .setValue(LiquidBlock.LEVEL,height==9?0:8);
            f.level.setBlockAndUpdate(cell,fill);
        }
        var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH);
        for(int step=1;step<=9;step++)f.level.setBlockAndUpdate(post.offset(0,step,16-step),stairs);
        f.worker.setPos(Vec3.atBottomCenterOf(post.south(17).above()));
        f.worker.setNoAi(false);
        var previous=new Vec3[]{f.worker.position()};
        var climbed=new boolean[1];
        h.onEachTick(()->{
            var position=f.worker.position();
            check(position.distanceToSqr(previous[0])<=1,"Aquarist skipped part of the physical route");
            previous[0]=position;
            if(position.y>post.getY()+8 && position.z>=post.getZ()+7 && !f.worker.isInWater())climbed[0]=true;
            if(!f.worker.isEyeInFluid(FluidTags.WATER))check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)==0,
                    "Phase timer advanced before the trip was complete");
        });
        h.succeedWhen(()->{
            check(climbed[0] && f.worker.isEyeInFluid(FluidTags.WATER)
                    && f.worker.position().distanceToSqr(Vec3.atBottomCenterOf(post.above()).add(0,.03,0))<.002
                    && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>15,
                    "Aquarist did not reach the submerged post through the outer rim: "+f.worker.position()+" "+AquaristWork.status(f.post));
            f.worker.setNoAi(true);
            area.release();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_raised_home",maxTicks=820)
    public static void aquarium_descends_from_a_raised_home_then_swims_to_work(GameTestHelper h) {
        var post=h.absolutePos(new BlockPos(18,2,8));
        var home=post.west(12).above(14);
        var f=raisedHomeAndTank(h,post,home);
        var level=f.level;
        f.worker.setPos(Vec3.atBottomCenterOf(home.west(2).below(8)));
        f.worker.setNoAi(false);
        float initialHealth=f.worker.getHealth();
        var climbed=new boolean[1];
        var previous=new Vec3[]{f.worker.position()};
        h.onEachTick(()->{
            var position=f.worker.position();
            check(position.distanceToSqr(previous[0])<=1,"Aquarist teleported on the commute from the residence");
            previous[0]=position;
            if(position.y>post.getY()+1.5 && position.y<post.getY()+5
                    && f.level.getBlockState(f.worker.blockPosition()).is(Blocks.LADDER))climbed[0]=true;
        });
        h.startSequence().thenWaitUntil(()->{
            check(climbed[0] && f.worker.isEyeInFluid(FluidTags.WATER)
                    && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>15 && f.worker.getHealth()>=initialHealth,
                    "Aquarist did not finish the ladder and water commute: "+f.worker.position()+" "+AquaristWork.status(f.post));
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 12100)).thenWaitUntil(()->{
            check(f.worker.getY()>=home.getY()+1 && Math.abs(f.worker.getX()-home.getX()-.5)<=3.5
                    && Math.abs(f.worker.getZ()-home.getZ()-.5)<=3.5 && f.worker.getHealth()>=initialHealth,
                    "Aquarist did not walk from the raised bank back to the upper residence: "+f.worker.position());
            f.worker.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_tower_meal",maxTicks=1250)
    public static void aquarium_uses_the_dry_staircase_for_a_daytime_meal_in_the_tower(GameTestHelper h) {
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(2,0,4)),h.absolutePos(new BlockPos(22,0,23)));
        area.whenReady(h,()->exerciseTowerMeal(h,area));
    }

    private static void exerciseTowerMeal(GameTestHelper h,br.com.kraftcity.test.IsolatedGameTestArea area) {
        var post=h.absolutePos(new BlockPos(18,2,8));
        var home=post.west(12).above(14);
        var f=raisedHomeAndTank(h,post,home);
        var plate=home.west(2).above();
        f.level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(f.level,plate,IronPlateBlock.Food.BREAD,7);
        link(f,0,AquaticSpecies.AXOLOTL);
        var data=ResidenceData.get(f.level);
        var diner=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,h.relativePos(home.south().above()));
        diner.setAge(0);
        diner.setVillagerData(diner.getVillagerData().withProfession(diner.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE));
        diner.setPos(Vec3.atBottomCenterOf(home.south().above()));
        diner.setNoAi(true);
        check(data.link(f.level,home,diner).equals("ok"),"Tower dining companion could not link to the residence");
        data.setResidentHunger(diner.getUUID(),2);
        var queued=new boolean[1];
        var usedLadder=new boolean[1];
        var fed=new boolean[1];
        long[] mealExperience=new long[1];
        f.worker.setNoAi(false);
        h.onEachTick(()->{
            if(ResidentialMeals.seated(diner)&&ResidentialMeals.eating(f.worker)
                    &&!ResidentialMeals.seated(f.worker)&&!f.worker.isInWater())queued[0]=true;
            if(f.level.getBlockState(f.worker.blockPosition()).is(Blocks.LADDER)
                    &&ResidentialMeals.eating(f.worker))usedLadder[0]=true;
            if(data.residentHunger(f.worker.getUUID())==16&&usedLadder[0])fed[0]=true;
        });
        h.startSequence().thenWaitUntil(()->check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>20,
                    "Aquarist did not start work before the meal: "+f.worker.position()+" "+AquaristWork.status(f.post)))
            .thenExecute(()->diner.setNoAi(false))
            .thenWaitUntil(()->check(ResidentialMeals.seated(diner),
                    "The tower plate was never occupied: "+diner.position()+" hunger="+data.residentHunger(diner.getUUID())
                        +" eating="+ResidentialMeals.eating(diner)+" stock="+f.level.getBlockState(plate)))
            .thenExecute(()->data.setResidentHunger(f.worker.getUUID(),7))
            .thenWaitUntil(()->check(data.residentHunger(diner.getUUID())==16,"First diner did not finish"))
            .thenExecute(()->IronPlateBlock.add(f.level,plate,IronPlateBlock.Food.ROAST,5))
            .thenWaitUntil(()->check(queued[0]&&fed[0]&&usedLadder[0]&&!f.worker.isInWater()
                        &&f.level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==4,
                    "Aquarist did not eat in the tower: "+f.worker.position()+" "+AquaristWork.status(f.post)))
            .thenExecute(()->mealExperience[0]=experience(f))
            .thenWaitUntil(()->check(f.worker.isEyeInFluid(FluidTags.WATER)&&experience(f)>mealExperience[0],
                    "Aquarist did not resume underwater care after the meal: "+f.worker.position()))
            .thenExecute(()->{
                f.worker.setNoAi(true);
                area.release();
            }).thenSucceed();
    }

    private static Fixture raisedHomeAndTank(GameTestHelper h,BlockPos post,BlockPos home){
        var f=fixture(h,post,home);
        var level=f.level;
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(7,7);
        for (var floor:BlockPos.betweenClosed(home.offset(-4,-14,-4),post.offset(4,0,15)))
            if(!floor.equals(post))level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for (var floor:BlockPos.betweenClosed(home.offset(-4,-9,-3),home.offset(3,-9,3)))
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        for (var floor:BlockPos.betweenClosed(home.offset(-4,0,-3),home.offset(3,0,3)))
            if(!floor.equals(home))level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(home.offset(3,-5,0),Blocks.STONE.defaultBlockState());
        var shaft=home.east(4);
        for(int y=-13;y<=2;y++){
            var rung=shaft.above(y);
            level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.WEST));
        }
        tank(f,9);
        var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH);
        for(int step=1;step<=9;step++)level.setBlockAndUpdate(post.offset(0,step,12-step),stairs);
        return f;
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_recover_entrance",maxTicks=520)
    public static void aquarium_distinguishes_water_obstructions_and_recovers_when_a_bank_opens(GameTestHelper h) {
        var post=h.absolutePos(new BlockPos(6,2,6));
        var home=post.offset(4,0,8);
        var f=fixture(h,post,home);
        for(var floor:BlockPos.betweenClosed(post.offset(-4,0,-4),post.offset(4,0,8)))
            if(!floor.equals(post) && !floor.equals(home))f.level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        tank(f,3);
        f.level.setBlockAndUpdate(post.above(),Blocks.GLASS.defaultBlockState());
        f.worker.setPos(Vec3.atBottomCenterOf(post.south(6).above()));
        f.worker.setNoAi(false);
        h.runAfterDelay(25,()->{
            check(AquaristWork.status(f.post).contains("Falta água acessível"),"Missing water was not diagnosed");
            f.level.setBlockAndUpdate(post.above(),Blocks.WATER.defaultBlockState());
        });
        h.runAfterDelay(115,()->{
            check(AquaristWork.status(f.post).contains("Sem caminho por terra")
                    && f.worker.getUUID().equals(f.post.worker) && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)==0,
                    "Blocked route misreported or started care: "+AquaristWork.status(f.post));
            var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH);
            for(int step=1;step<=3;step++)f.level.setBlockAndUpdate(post.offset(0,step,6-step),stairs);
        });
        h.succeedWhen(()->{
            check(f.worker.isEyeInFluid(FluidTags.WATER) && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>15,
                    "Aquarist did not resume after opening the bank: "+f.worker.position()+" "+AquaristWork.status(f.post));
            f.worker.setNoAi(true);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_five_births",maxTicks=24300)
    public static void aquarium_completes_five_authorized_births_without_sharing_a_queue(GameTestHelper h) {
        var area=new br.com.kraftcity.test.IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(0,0,0)),h.absolutePos(new BlockPos(36,0,12)));
        area.whenReady(h,()->exerciseFiveBirths(h,area::release));
    }

    private static void exerciseFiveBirths(GameTestHelper h,Runnable release) {
        var f=fixture(h);
        var other=fixture(h,20);
        tank(f,3);
        tank(other,3);
        // These fixtures drive the breeding action directly. Keep the inactive
        // workers above the roof and the native squid in water throughout the long test.
        for(var resident:List.of(f,other)){
            var roof=resident.post.pos.above(4);
            for(var cell:BlockPos.betweenClosed(roof.offset(-2,0,-2),roof.offset(2,0,2)))
                resident.level.setBlockAndUpdate(cell,Blocks.GLASS.defaultBlockState());
            resident.worker.setNoGravity(true);
            resident.worker.setPos(Vec3.atBottomCenterOf(roof.above()));
        }
        var parent=link(f,0,AquaticSpecies.SQUID);
        var mate=link(f,1,AquaticSpecies.SQUID);
        parent.setNoAi(true);
        mate.setNoAi(true);
        var unrelated=link(other,0,AquaticSpecies.SQUID);
        check(!AquaristWork.canQueue(f.level,other.post,AquaticSpecies.SQUID)
                && !AquariumAnimals.protects(parent,unrelated),"Neighboring posts shared parents");
        for(int order=0;order<5;order++)AquaristWork.adjustQueue(f.level,f.post,AquaticSpecies.SQUID,1);
        f.post.setItem(AquaristWork.KELP,new ItemStack(Items.KELP,6));
        var sequence=h.startSequence();
        for(int birth=0;birth<5;birth++){
            int completed=birth+1;
            if(birth>0){
                // The native squid now has an age cooldown in addition to the saved order cooldown.
                sequence.thenIdle(AquaristWork.BREED_INTERVAL-1).thenExecute(()->{
                    AquaristWork.maintain(f.level,f.post,f.worker);
                    check(AquaristWork.pending(f.post,AquaticSpecies.SQUID)==6-completed
                            &&f.post.getItem(AquaristWork.KELP).getCount()==7-completed,"Birth before the full cooldown");
                }).thenIdle(1);
            }
            sequence.thenExecute(()->{
                AquaristWork.maintain(f.level,f.post,f.worker);
                AquaristWork.maintain(f.level,f.post,f.worker);
                check(AquaristWork.pending(f.post,AquaticSpecies.SQUID)==5-completed
                        && f.post.getItem(AquaristWork.KELP).getCount()==6-completed,
                        "Queue or kelp after birth "+completed+": "+AquaristWork.status(f.post)
                            +" worker alive="+f.worker.isAlive()+" parents="
                            +((net.minecraft.world.entity.AgeableMob)parent).getAge()+"/"
                            +((net.minecraft.world.entity.AgeableMob)mate).getAge());
                check(AquaristWork.pending(other.post,AquaticSpecies.SQUID)==0,"Queue crossed into the other post");
            });
        }
        sequence.thenExecute(()->{
            int offspring=f.level.getEntitiesOfClass(Mob.class,AquariumAnimals.territory(f.post.pos),animal ->
                    animal.isAlive() && animal.getPersistentData().read("KraftCityAquariumBirthPost",
                            net.minecraft.core.UUIDUtil.CODEC).filter(f.post.id::equals).isPresent()).size();
            int managed=AquariumAnimals.caredFor(f.level,f.post);
            check(offspring==5&&managed==2,"Expected five live offspring and two managed parents: "
                    +offspring+" offspring, "+managed+" managed");
        }).thenExecute(release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_swim",maxTicks=820)
    public static void aquarium_swims_to_surface_and_back_in_the_work_cycle(GameTestHelper h) {
        var f=fixture(h);
        tank(f,25);
        var tank=AquariumWater.scan(f.level,f.worker,f.post.pos);
        check(tank!=null&&tank.surfaces().keySet().stream().allMatch(pos->pos.getY()==f.post.pos.getY()+25),"Cannot use the 25-block surface");
        check(AquaristWork.bounds(f.post.pos).getYsize()==3 && AquariumAnimals.territory(f.post.pos).getYsize()==51,
                "Professional and animal bounds are mixed");
        f.worker.setNoAi(false);
        f.worker.setAirSupply(1);
        double[] surfaceRange={Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY};
        check(f.worker.getY() < f.post.pos.getY()+2,"Fixture started at the surface");
        h.startSequence().thenWaitUntil(()->{
            check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>=20&&f.worker.getAirSupply()>=f.worker.getMaxAirSupply()-1
                            &&!AquaristWork.swimming(f.worker),
                    "Aquarist did not hold position breathing underwater: "+f.worker.position()+" "+AquaristWork.status(f.post)
                    +" elapsed="+AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)+" air="+f.worker.getAirSupply());
        }).thenExecute(()->AquaristWork.state(f.post).putInt("phase_elapsed",2999)).thenWaitUntil(()->{
            check(f.worker.getY()>f.post.pos.getY()+10 && f.worker.getY()<f.post.pos.getY()+16,"Did not swim through the middle");
        }).thenWaitUntil(()->{
            check(AquaristWork.floating(f.worker)&&!AquaristWork.swimming(f.worker),
                    "Surface phase did not settle: "+f.worker.position()+" "+AquaristWork.status(f.post));
            var water=f.post.pos.above(25);
            double waterline=water.getY()+f.level.getFluidState(water).getHeight(f.level,water);
            double immersed=(waterline-f.worker.getY())/f.worker.getBbHeight();
            check(immersed>.44&&immersed<.56&&!f.worker.isEyeInFluid(net.minecraft.tags.FluidTags.WATER),
                    "Aquarist is not half submerged with its head above water");
            surfaceRange[0]=Math.min(surfaceRange[0],f.worker.getY());
            surfaceRange[1]=Math.max(surfaceRange[1],f.worker.getY());
            check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>=65
                            &&surfaceRange[1]-surfaceRange[0]>.09&&surfaceRange[1]-surfaceRange[0]<.15,
                    "Expected gentle physical bobbing: "+(surfaceRange[1]-surfaceRange[0]));
        }).thenExecute(()->AquaristWork.state(f.post).putInt("phase_elapsed",2999)).thenWaitUntil(()->{
            check(f.worker.getY()<f.post.pos.getY()+1.2 && !AquaristWork.state(f.post).getBooleanOr("surface", false)
                            &&!AquaristWork.floating(f.worker),
                    "Aquarist did not swim down: "+f.worker.position()+" "+AquaristWork.status(f.post));
        }).thenExecute(()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.level, 13000);
            check(!AquaristWork.tick(f.level,f.post,f.worker),"Work continues during the night");
            f.worker.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/aquarist_residence",maxTicks=1400)
    public static void aquarium_takes_a_meal_sleeps_and_resumes_work(GameTestHelper h) {
        var post=h.absolutePos(new BlockPos(10,3,14));
        var home=post.offset(0,3,-8);
        var f=fixture(h,post,home);
        for (var floor : BlockPos.betweenClosed(home.offset(-4,0,-4),post.offset(4,3,4))) {
            if (floor.equals(home) || Math.abs(floor.getX()-post.getX())<=1
                    && floor.getZ()>=post.getZ()-3 && floor.getZ()<=post.getZ()+1) continue;
            f.level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        }
        for (var cell : BlockPos.betweenClosed(post.offset(-2,0,-4),post.offset(2,3,2))) {
            if (cell.equals(post)) continue;
            boolean wall=Math.abs(cell.getX()-post.getX())==2 || cell.getZ()==post.getZ()-4 || cell.getZ()==post.getZ()+2;
            f.level.setBlockAndUpdate(cell,wall || cell.getY()==post.getY() ? Blocks.STONE.defaultBlockState()
                    : Blocks.WATER.defaultBlockState());
        }
        ((ResidentialAnchorBlockEntity)f.level.getBlockEntity(home)).setDimensions(7,5);
        var plate=home.offset(2,1,0);
        f.level.setBlockAndUpdate(plate,ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(f.level,plate,IronPlateBlock.Food.ROAST,7);
        var bed=home.offset(-2,1,1);
        var bedState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        f.level.setBlockAndUpdate(bed,bedState.setValue(BedBlock.PART,BedPart.FOOT));
        f.level.setBlockAndUpdate(bed.north(),bedState.setValue(BedBlock.PART,BedPart.HEAD));
        var residences=ResidenceData.get(f.level);
        var elapsed=new int[1];
        f.worker.setPos(Vec3.atBottomCenterOf(post.above()));
        f.worker.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>=30 && f.worker.isEyeInFluid(FluidTags.WATER),
                    "Aquarist did not begin submerged care: "+AquaristWork.status(f.post));
        }).thenExecute(()->residences.setResidentHunger(f.worker.getUUID(),8)).thenExecuteAfter(100,()->{
            check(residences.residentHunger(f.worker.getUUID())==8&&f.worker.isEyeInFluid(FluidTags.WATER),
                    "Exactly half fullness started a daytime meal");
            residences.setResidentHunger(f.worker.getUUID(),7);
        }).thenWaitUntil(()->{
            check(residences.residentHunger(f.worker.getUUID())==16 && !f.worker.isInWater()
                    && f.level.getBlockState(plate).getValue(IronPlateBlock.PORTIONS)==4,
                    "Aquarist did not eat from its plate: "+f.worker.position()+" "+AquaristWork.status(f.post));
            elapsed[0]=AquaristWork.state(f.post).getIntOr("phase_elapsed", 0);
        }).thenWaitUntil(()->{
            check(AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>elapsed[0]+10 && f.worker.isEyeInFluid(FluidTags.WATER)
                    && !ResidentialMeals.ownsNavigation(f.worker),"Aquarist did not resume care after lunch: "+f.worker.position());
        }).thenExecute(()->{
            elapsed[0]=AquaristWork.state(f.post).getIntOr("phase_elapsed", 0);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.level, 13200);
        }).thenWaitUntil(()->{
            check(f.worker.isSleeping() && f.worker.getSleepingPos().orElseThrow().equals(bed.north())
                    && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)==elapsed[0],
                    "Aquarist did not sleep in its own bed: "+f.worker.position());
        }).thenExecute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(f.level, 1000)).thenWaitUntil(()->{
            check(!f.worker.isSleeping() && AquaristWork.state(f.post).getIntOr("phase_elapsed", 0)>elapsed[0]+10
                    && f.worker.isEyeInFluid(FluidTags.WATER),"Aquarist did not resume care in the morning: "+f.worker.position());
            f.worker.setNoAi(true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=480, environment="residenciasaldeoes:batch/parity_aquarist_dusk")
    public static void parity_aquarist_climbs_out_of_a_deep_tank_and_sleeps_at_dusk(GameTestHelper h) {
        var level = h.getLevel();
        var post = h.absolutePos(new BlockPos(7, 16, 7));
        var home = post.south(12);
        for (var cell : BlockPos.betweenClosed(post.offset(-4, 0, -3), home.offset(4, 0, 4)))
            level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        var f = fixture(h, post, home);
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        tank(f, 6);
        for (int step = 0; step < 6; step++)
            level.setBlockAndUpdate(post.south(9 - step).above(step), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(post.south(3).above(6), Blocks.STONE.defaultBlockState());
        var bed = home.east().above();
        var red = ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                .setValue(BedBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(bed.west(), red);
        level.setBlockAndUpdate(bed, red.setValue(BedBlock.PART, BedPart.HEAD));
        f.post.setItem(0,new ItemStack(Items.COD_BUCKET));
        f.post.setItem(1,new ItemStack(Items.COD_BUCKET));
        f.worker.setPos(Vec3.atBottomCenterOf(home.west(2).above()));
        f.worker.setNoAi(false);
        var dry = new boolean[1];
        var resting = new boolean[1];
        h.onEachTick(() -> {
            if (resting[0] && !f.worker.isInWater() && f.worker.getY() >= post.getY() + 6.8) dry[0] = true;
        });
        h.startSequence().thenWaitUntil(() -> check(experience(f) > 0 && f.worker.isEyeInFluid(FluidTags.WATER),
                "Aquarist did not begin underwater work: "+f.worker.position()+" / "+AquaristWork.status(f.post)))
                .thenExecute(() -> {
                    resting[0] = true;
                    ForgeFixtures.setDayTime(level, 13_005);
                }).thenWaitUntil(() -> check(dry[0] && f.worker.getSleepingPos().filter(bed::equals).isPresent(),
                        "Aquarist did not climb out of the tank and reach its bed: " + f.worker.position()))
                .thenExecute(() -> check(f.worker.getHealth() == f.worker.getMaxHealth(), "Aquarist was injured on the route home"))
                .thenSucceed();
    }
}
