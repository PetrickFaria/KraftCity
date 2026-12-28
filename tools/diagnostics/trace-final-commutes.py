from pathlib import Path

test_root = Path("src/gametest/java/br/com/kraftcity")
aquarium = test_root / "aquarium/AquaristGameTests.java"
source = aquarium.read_text()
at = source.index("        h.onEachTick(()->{\n", source.index("private static void exerciseTowerMeal"))
at = source.index("\n", at) + 1
source = source[:at] + """            if(f.level.getGameTime()%20==0)System.out.println("AQUARIUM_COMMUTE "+f.level.getGameTime()
                +" local="+f.level.getDayTime()+" post="+f.post.pos+" worker="+f.worker.position()
                +" hunger="+data.residentHunger(f.worker.getUUID())+" eating="+ResidentialMeals.eating(f.worker)
                +" status="+AquaristWork.status(f.post)+" diner="+diner.position()
                +" dinerHunger="+data.residentHunger(diner.getUUID())+" portions="+f.level.getBlockState(plate)
                +" queued="+queued[0]+" ladder="+usedLadder[0]+" fed="+fed[0]);
""" + source[at:]
aquarium.write_text(source)
traffic = test_root / "employment/ComparativeResidentGameTests.java"
source = traffic.read_text()
at = source.index("        helper.onEachTick(()->{\n", source.index("public static void resident_takes_side_route_around_occupied_lane"))
at = source.index("\n", at) + 1
source = source[:at] + """            if(level.getGameTime()%10==0)System.out.println("SIDE_ROUTE "+level.getGameTime()
                +" local="+level.getDayTime()+" start="+waitingAt+" walker="+walker.position()
                +" occupant="+occupant.position()+" goal="+goal+" side="+side+" usedSide="+routeTaken[0]
                +" navigation="+walker.getNavigation().getTargetPos()+"/"+walker.getNavigation().isDone());
""" + source[at:]
traffic.write_text(source)
