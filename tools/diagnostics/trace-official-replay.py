from pathlib import Path

folder = Path("src/gametest/java/br/com/kraftcity")
path = folder / "test/IndustryGameTests.java"
source = path.read_text()
target = "        var crossed=new HashSet<UUID>();\n"
at = source.index(target, source.index("private static void exerciseSixAnimalReduction"))
source = source[:at] + """        h.onEachTick(()->{
            if(f.l.getGameTime()%20!=0)return;
            var nav=f.v.getNavigation();
            System.out.println("HERD_TICK "+f.l.getGameTime()+" local="+f.l.getDayTime()
                +" post="+f.p+" worker="+f.v.position()+" nav="+nav.getTargetPos()+"/"+nav.isDone()
                +" width="+IndustrialRules.size(f.l,f.s)+" pending="+f.s.industry.getIntOr("husbandry_pending_width",0)
                +" flags="+f.v.getPersistentData()+" state="+f.s.industry
                +" gate="+f.l.getBlockState(gate)
                +" extras="+extras.stream().map(a->a.position()+":"+a.getNavigation().getTargetPos()
                    +"/"+a.getNavigation().isDone()+"/"+a.isNoAi()).toList());
        });
""" + source[at:]
path.write_text(source)
