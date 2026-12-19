package dev.rebirth.beyondvillagers;

import java.util.*;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Actions.Definition;

/** Read-only operator view. No commands, scheduling or packet transport. */
final class ResidentProjection {
    static List<String> diagnostics(Residents a) {
        var lines=new ArrayList<String>();
        var m=a.mind;
        var d=a.demand;
        lines.add("Agent "+a.id.id()+" "+(m==null?a.travel==null?"IDLE":a.travel.phase:m.phase));
        if(OperationGuard.isolated(a.body)) lines.add("ESCROW · материальные операции заблокированы");
        var bag=a.body.getInventory();
        var slots=new ArrayList<String>();
        for(int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            if(!stack.isEmpty()) slots.add(i+" "+WorkSight.item(stack).key()+" ×"+stack.getCount());
        }
        lines.add("Сумка "+shorten(slots.toString()));
        if(d!=null) {
            var debt=a.body.getPersistentData().getCompound(d.key);
            lines.add("Maintenance "+d.item.key()+" "+d.low+" → "+d.target+"  #"+d.generated+
                    " retry="+(debt.getBoolean("spent")?1:0)+"/1 failures="+debt.getInt("failures")+
                    " "+debt.getString("reason"));
        }
        var el=a.experience;
        long now=WorldClock.of(a.body.getServer()).tick().value();
        var context=BodyAction.startContext(a.body);
        var estimate=el.ownEstimate(now,context);
        var lastPlan=m==null?null:m.history.peekLast();
        String impact="";
        if(lastPlan!=null) {
            boolean walked=lastPlan.steps().stream().anyMatch(s->s.action()==Definition.MOVE_TO);
            impact=lastPlan.changedSource()?"смена источника":!walked?"без шага":
                    lastPlan.walkTicks()!=Definition.MOVE_TO.ticks?"цена изменена":
                    m.planWalk.basis()==Experience.Basis.SUPPORTED?"исходная цена маршрута":m.planWalk.basis().name();
        }
        lines.add("EL "+el.mode+" шаг по ровному, рука пуста · n="+estimate.count()+"/"+el.state().total()
                +" "+Definition.MOVE_TO.ticks+"→"+estimate.ticks()+"t "+estimate.basis()+" "+el.error());
        if(el.observation()!=Experience.Mode.OFF || el.observed().total()>0 || !el.observationError().isEmpty()) {
            var hypothesis=el.observationEstimate(now);
            var selected=el.snapshot(now,context);
            lines.add("OL "+el.observation()+" n="+hypothesis.count()+"/"+el.observed().total()
                    +" "+hypothesis.basis()+" · выбор "+selected.basis()+" "+selected.ticks()+"t "+el.observationError());
        }
        if(el.communication!=Experience.Mode.OFF || !el.reports().entries().isEmpty() || !el.reportError().isEmpty()) {
            var report=el.reports().estimate(now);
            long latest=el.reports().entries().stream().mapToLong(r->r.claim().last()).max().orElse(-1);
            lines.add("CL "+el.communication+" n="+el.reports().entries().size()+" "+report.basis()+" "+report.ticks()+"t"
                    +(m==null?"":" Q="+(m.conversation.asked()?1:0)+" R="+m.conversation.delivered+" X="+m.conversation.rejected)
                    +" · выбор "+el.snapshot(now,context).basis()+" "+el.reportError());
            lines.add("CL "+context+" · первичный опыт · возраст "+(latest<0?"—":(now-latest)+"t")
                    +" · "+(el.reportError().isEmpty()?report.basis():"INVALID"));
        }
        if(lastPlan!=null) {
            var walk=lastPlan.steps().stream().filter(s->s.action()==Definition.MOVE_TO).findFirst();
            String price=walk.map(s->s.leg().ordinary()?" · шаг "+lastPlan.walkTicks()+"t":
                    " · отрезок "+s.leg().baseline()+"t").orElse("");
            lines.add("Последний план · "+impact+price);
        }
        if(a.travel!=null || el.experimental!=Experience.Mode.OFF || !el.routeError().isEmpty()) {
            lines.add("Experimental "+el.experimental+" · пары "+el.routes().pairs().size()+"/16 "+el.routeError());
            var x=a.travel;
            if(x!=null) {
                lines.add("Дойти "+DebugFrame.xyz(x.target)+" · "+x.phase+" · "+x.reason+" · осталось "+Math.max(0,1600-x.elapsed)+"t");
                if(x.utility!=null) lines.add("Разведка "+x.utility.explore()+" Δ"+x.utility.gain()+"t · окупаемость "+(x.utility.breakEven()==0?"—":x.utility.breakEven()));
                if(x.design!=null) {
                    lines.add("A "+x.design.a().summary());
                    if(x.design.comparable()) {
                        lines.add("B "+x.design.b().summary()+" · B быстрее A ≥2t?");
                        lines.add("Пробы "+x.runs.stream().map(r->(r.b()?"B":"A")+r.ticks()).toList()+" · "+x.status);
                    }
                }
                lines.add("Возврат "+x.returnTicks+"t · ожидание "+x.waitingTicks+"t · движение "+(x.chosenB?"B":"A")+" "+x.applicationTicks+"t");
            }
        }
        if(el.concept!=Experience.Mode.OFF || !el.concepts.error.isEmpty() || !el.concepts.book.facts().isEmpty()) {
            var book=el.concepts.book;
            lines.add("Concept "+el.concept+" · свои попытки "+book.facts().size()+" групп "+book.slots()+"/32 "+el.concepts.error);
            book.facts().stream().map(f->f.context()).distinct().limit(2).forEach(scope->
                dev.rebirth.beyondvillagers.awake.Concepts.derive(a.id,book,scope,now).ifPresent(c->{
                    lines.add("Запас +1 "+shorten(scope.output().key())+" #"+c.id().toString().substring(0,8)+
                            " r"+c.revision()+" "+c.status()+" · исключения "+c.exceptions().size());
                    lines.add("Ровно, рука пуста · правило "+scope.breakTicks()+"t · добыча "+c.mined()+" · подбор "+c.loose());
                }));
        }
        if(m==null) return lines;
        if(m.supply.choice!=null || el.experimental!=Experience.Mode.OFF || el.concept!=Experience.Mode.OFF) {
            var study=m.supply;
            lines.add("Получение "+study.reason+" · анализ "+study.reasoningNs/1000+" µs · опыты "+
                    el.supply.book.facts().size()+" "+el.supply.error);
            if(study.choice!=null) {
                var o=study.choice.offer();
                lines.add("Блок "+o.a()+"t / предмет "+o.b()+"t · "+study.choice.reason()+" · "+study.choice.price());
                if(study.study!=null) lines.add( "Резерв с ожиданием "+o.utility(2).reservedTicks()+"t");
                lines.add("Факт без ходьбы "+study.samples.stream().map(f->f.handling()+"t "+f.outcome()).toList());
            }
        }
        var want=m.goal.desired();
        lines.add((d==null?"Operator ":"Demand ")+want.item().key()+" "+m.count()+"/"+want.minimum().value()+" "+m.phase);
        lines.add(m.reason+"  Попытки "+m.attempts+"/32   Сбои "+m.failures+" (пауза 5, предел 8)");
        if(m.phase==Awakening.Phase.SUSPENDED) {
            lines.add(waitReason(m));
            lines.add("Область "+m.area.radius()+" от "+m.area.center().toShortString()+"  Время "+m.elapsedTicks+"/1600 т");
        }
        if(m.plan!=null) {
            var plan=m.plan;
            lines.add(plan.status()+" участок "+plan.prefixCost()+"t, прогноз "+plan.cost()+"t  Варианты "+plan.alternatives());
            lines.add(shorten(plan.steps().stream().skip(m.index).map(step->step.action().name()).toList().toString()));
            var step=plan.steps().get(m.index);
            lines.add(DebugFrame.xyz(step.target())+" → "+step.action().effect+"? "+
                    (m.current==null?"":m.current.state+" "+m.current.age+"t"));
        }
        var last=m.feedback.peekLast();
        if(last!=null) {
            String effect=last.step().action()==Definition.MOVE_TO?
                    String.format(Locale.ROOT," %.2f бл. · %d/%dt",last.distance(),last.ticks(),last.prediction()):" +"+last.delta();
            lines.add(last.step().action()+" "+last.execution()+" "+last.result().effect()+effect+" "+last.result().detail());
        }
        if(!m.decisions.isEmpty()) {
            var decision=m.decisions.getLast();
            lines.add("План "+decision.plan()+" · job "+decision.job()+" · "+decision.reason()
                    +" · "+decision.source()+" · FKB "+decision.rules()+" · "+decision.basis());
        }
        lines.add("GOAP "+m.nodes+" RAP "+m.paths+" / "+m.attempts*512+"   "+m.workerNs/1000+" µs (RAP "+m.routeNs/1000+") FKB "+m.rules);
        return lines;
    }
    private static String waitReason(Awakening m) {
        if(m.reason.startsWith("BUDGET_")) return "Лимит исчерпан. Автоповтора нет.";
        if(m.reason.contains("UNCERTAIN") || m.reason.contains("RECONCILIATION")) return "Нужна /rebirth reconcile. Повтор запрещён.";
        if(m.reason.equals("NO_PLAN_WITHIN_BUDGET")) return "Исчерпан бюджет поиска. Жду изменения условий";
        if(m.reason.equals("physical safety")) return BodyAction.moving(m.owner.body)?
                "Жду снижения скорости до безопасной для работы":"Ожидание безопасных условий";
        if(m.waitingOn==null) return "Ожидание изменения условий";
        var scene=m.waitingOn.scene();
        if(scene.capacity()<m.goal.desired().minimum().value()-scene.stock()) return "Ожидание места в сумке";
        if(scene.sources().isEmpty()) return m.waitingOn.outside()?"Ресурс виден за границей. Жду доступный в области":
                "В области цель не замечена. Жду новые сведения";
        if(m.avoid.containsAll(scene.sources())) return "Источники отклонены после отказов. Жду изменений";
        var catalog=RebirthBeyondVillagers.FKB.active(m.owner.body.getServer());
        if(scene.sources().stream().allMatch(s->{
            var r=catalog.harvest().get(s.form());
            return r!=null && r.tool()!=null && !r.tool().equals(scene.hand()) && !scene.tools().contains(r.tool());
        })) return "Ожидание инструмента";
        return "Видно "+scene.sources().size()+". Нет подтверждённого пути или действия";
    }
    private static String shorten(String text) {
        return text.length()<=76?text:text.substring(0,75)+"…";
    }

}
