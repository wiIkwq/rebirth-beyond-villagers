package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import dev.rebirth.beyondvillagers.perception.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import java.util.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

/** Bounded receding horizon. One conditional stock increment per plan. */
public final class Planning {
    private Planning() {}
    public enum Status { FOUND, PARTIAL, NEEDS_INFORMATION, NO_PLAN_WITHIN_BUDGET, UNSUPPORTED,
        INFEASIBLE_UNDER_MODEL, CANCELLED, STALE }
    public record Source(Cell cell,Ref form) {}
    public record Scene(Cell start,Set<Cell> floor,List<Source> sources,int stock,int capacity,Ref hand,Set<Ref> tools,
                        Cell center,int radius,Set<Cell> slabs,Motor.Body body) {
        public Scene(Cell start,Set<Cell> floor,List<Source> sources,int stock,int capacity,Ref hand,Set<Ref> tools,
                     Cell center,int radius,Set<Cell> slabs) {
            this(start,floor,sources,stock,capacity,hand,tools,center,radius,slabs,new Motor.Body(.6,1.95,true));
        }
        public Scene(Cell start,Set<Cell> floor,List<Source> sources,int stock,int capacity,Ref hand,Set<Ref> tools) {
            this(start,floor,sources,stock,capacity,hand,tools,start,6,Set.of());
        }
        public Scene {
            floor=Set.copyOf(floor);
            slabs=Set.copyOf(slabs);
            sources=List.copyOf(sources);
            tools=Set.copyOf(tools);
            if(stock<0 || capacity<0 || sources.size()>32) throw new IllegalArgumentException();
        }
    }
    public record Input(Goal goal,Scene scene,Map<Ref,Harvest> rules,Set<Cell> visited,
                        Set<Source> avoid,int budget,Source reposition,Experience.Estimate walk) {
        public Input(Goal goal,Scene scene,Map<Ref,Harvest> rules,Set<Cell> visited,Set<Source> avoid,int budget,Source reposition) {
            this(goal,scene,rules,visited,avoid,budget,reposition,Experience.Estimate.prior(Experience.Basis.OFF));
        }
        public Input(Goal goal,Scene scene,Map<Ref,Harvest> rules,Set<Cell> visited,Set<Source> avoid,int budget) {
            this(goal,scene,rules,visited,avoid,budget,null);
        }
        public Input {
            rules=Map.copyOf(rules);
            visited=Set.copyOf(visited);
            avoid=Set.copyOf(avoid);
            if(budget<0 || budget>2048) throw new IllegalArgumentException();
        }
    }
    public record Plan(Status status,List<Step> steps,Source source,long deficit,int cost,int expanded,int paths,int alternatives,
                       int walkTicks,boolean changedSource,boolean priceSensitive) {
        Plan(Status status,List<Step> steps,Source source,long deficit,int cost,int expanded,int paths,int alternatives) {
            this(status,steps,source,deficit,cost,expanded,paths,alternatives,MOVE_TO.ticks,false,false);
        }
        public int prefixCost() {
            return cost-(!steps.isEmpty() && steps.get(steps.size()-1).action()==BREAK_BLOCK?PICKUP_ITEM.ticks:0);
        }
        public Plan { steps=List.copyOf(steps); }
    }
    private static final Map<Predicate,List<Definition>> producers=new EnumMap<>(Predicate.class);
    static {
        for(var action:Definition.values()) producers.computeIfAbsent(action.effect,key->new ArrayList<>()).add(action);
    }
    private static final class Budget {
        int left,expanded,paths,alternatives,reserve;
        boolean truncated;
        long routeNs;
        Acquisition.Choice choice;
        long reasoningNs;
        Budget(int limit) { left=limit; }
        boolean spend(boolean route) {
            if(left<=reserve) { truncated=true; return false; }
            left--;
            if(route) paths++; else expanded++;
            return true;
        }
    }
    private static int distance(Cell a,Cell b) {
        return Math.abs(a.x()-b.x())+Math.abs(a.z()-b.z())+Math.abs(a.y()-b.y());
    }
    private record Frontier(Cell stand,Cell face) {}
    // Foot cells at y or y+1/2. A step requires clearance above both footprints.
    private record Terrain(Set<Cell> stand,Set<Cell> slabs,Set<Cell> air,Motor.Body body) {
        int height(Cell c) { return 2*c.y()+(slabs.contains(c)?1:0); }
        boolean edge(Cell a,Cell b) {
            if(!stand.contains(b)) return false;
            int delta=height(b)-height(a);
            if(delta==0) return true;
            var lower=delta>0?a:b;
            return Math.abs(delta)==1 && air.contains(Avs.next(Avs.next(lower,1),1));
        }
    }
    private enum Approach {
        EXACT, CONTACT, REPOSITION, MINE;
        boolean reached(Cell feet,Cell target) {
            int dy=target.y()-feet.y();
            int horizontal=distance(feet,target)-Math.abs(dy);
            if(this==EXACT) return feet.equals(target);
            // The server still checks the actual tool, eye distance and first hit.
            return horizontal<=1 && (dy==0 || this==MINE && dy>0 && dy<=4);
        }
    }
    private record Node(Cell cell,int g,int f) {}
    private static List<Cell> route(Cell from,Cell to,Terrain terrain,Budget budget,Approach approach) {
        long start=System.nanoTime();
        try { return searchRoute(from,to,terrain,budget,approach); }
        finally { budget.routeNs+=System.nanoTime()-start; }
    }
    private static List<Cell> searchRoute(Cell from,Cell to,Terrain terrain,Budget budget,Approach approach) {
        var open=new PriorityQueue<Node>(Comparator.comparingInt(Node::f).thenComparing(Node::cell,Avs.ORDER));
        var cost=new HashMap<Cell,Integer>();
        var parent=new HashMap<Cell,Cell>();
        open.add(new Node(from,0,0));
        cost.put(from,0);
        while(!open.isEmpty() && budget.spend(true)) {
            var n=open.remove();
            if(cost.get(n.cell)!=n.g) continue;
            // A visible drop under an overhang may fail the physical ray from this side.
            if(approach.reached(n.cell,to) && (approach!=Approach.REPOSITION || !n.cell.equals(from))) {
                var path=new ArrayList<Cell>();
                for(var p=n.cell;!p.equals(from);p=parent.get(p)) path.add(p);
                Collections.reverse(path);
                return Motor.smooth(from,path,terrain.stand,terrain.slabs,terrain.body);
            }
            if(n.g>=12) continue;
            for(int i:new int[]{0,2,3,5}) for(int dy=-1;dy<=1;dy++) {
                var side=Avs.next(n.cell,i);
                var p=new Cell(side.x(),side.y()+dy,side.z());
                if(!terrain.edge(n.cell,p) || cost.getOrDefault(p,99)<=n.g+1) continue;
                cost.put(p,n.g+1);
                parent.put(p,n.cell);
                open.add(new Node(p,n.g+1,n.g+1+Math.max(0,distance(p,to)-Math.abs(p.y()-to.y())-(approach==Approach.EXACT?0:1))));
            }
        }
        return null;
    }
    // Regress only the relevant predicates, then search forward over their finite bindings.
    private static void relevant(Predicate goal,Set<Definition> result) {
        relevant(goal,result,producers);
    }
    static void relevant(Predicate goal,Set<Definition> result,Map<Predicate,List<Definition>> index) {
        for(var producer:index.getOrDefault(goal,List.of())) if(result.add(producer))
            for(var p:producer.requires) relevant(p,result,index);
    }
    private record World(int position,boolean facing,boolean equipped,boolean loose,int stock) {}
    private record Branch(World world,List<Step> steps,int cost) {}
    private record Binding(Source source,List<Cell> path,Harvest rule,Ref item,Scene scene,int walkTicks) {
        World initial() {
            return new World(0,false,rule==null || rule.tool()==null || rule.tool().equals(scene.hand),rule==null,scene.stock);
        }
        boolean holds(World w,Predicate p) {
            return switch(p) {
                case STAND -> w.position<path.size();
                case AT -> w.position==path.size();
                case FACING -> w.facing;
                case BLOCK -> rule!=null && !w.loose;
                case LOOSE -> w.loose;
                case EQUIPPED -> w.equipped;
                case OWNED -> rule!=null && rule.tool()!=null && scene.tools.contains(rule.tool());
                case CAPACITY -> scene.capacity>0;
                default -> false;
            };
        }
        Branch apply(Branch b,Definition a) {
            var w=b.world;
            for(var p:a.requires) if(!holds(w,p)) return null;
            var next=switch(a.effect) {
                case AT -> new World(w.position+1,false,w.equipped,w.loose,w.stock);
                case FACING -> new World(w.position,true,w.equipped,w.loose,w.stock);
                case EQUIPPED -> new World(w.position,w.facing,true,w.loose,w.stock);
                case LOOSE -> new World(w.position,w.facing,w.equipped,true,w.stock);
                case STOCK -> new World(w.position,w.facing,w.equipped,w.loose,Math.incrementExact(w.stock));
                default -> w;
            };
            if(next.equals(w)) return null;
            var steps=new ArrayList<>(b.steps);
            var leg=a==MOVE_TO?Motor.leg(scene.start,path,w.position,scene.slabs):Motor.Leg.UNIT;
            steps.add(new Step(a,a==MOVE_TO?path.get(w.position):source.cell,
                    a==EQUIP_ITEM?rule.tool():a==PICKUP_ITEM?item:source.form,
                    a==MOVE_TO && scene.slabs.contains(path.get(w.position)),leg));
            int ticks=a==BREAK_BLOCK?rule.ticks():a.ticks;
            if(a==MOVE_TO) {
                ticks=leg.ordinary()?walkTicks:leg.baseline();
                if(!b.steps.isEmpty() && b.steps.get(b.steps.size()-1).action()==MOVE_TO) ticks--;
            }
            return new Branch(next,steps,b.cost+ticks);
        }
        Branch search(Set<Definition> actions,Budget budget) {
            var open=new PriorityQueue<Branch>(Comparator.comparingInt(Branch::cost));
            var closed=new HashSet<World>();
            open.add(new Branch(initial(),List.of(),0));
            while(!open.isEmpty() && budget.spend(false)) {
                var b=open.remove();
                if(!closed.add(b.world)) continue;
                if(b.world.stock>scene.stock) {
                    var replay=new Branch(initial(),List.of(),0);
                    for(var step:b.steps) replay=apply(replay,step.action());
                    return b.equals(replay)?b:null;
                }
                for(var a:actions) {
                    var next=apply(b,a);
                    if(next!=null && !closed.contains(next.world)) open.add(next);
                }
            }
            return null;
        }
    }

    private static Terrain terrain(AgentView view,Scene s) {
        var solid=Avs.segment(view.samples()).membership();
        var air=VoidGraph.build(view.samples()).regions();
        var stand=new TreeSet<Cell>(Avs.ORDER);
        for(var c:s.floor) if(solid.containsKey(Avs.next(c,4)) && air.containsKey(c)
                && air.containsKey(Avs.next(c,1))) stand.add(c);
        for(var c:s.slabs) if(solid.containsKey(c) && air.containsKey(Avs.next(c,1))
                && air.containsKey(Avs.next(Avs.next(c,1),1))) stand.add(c);
        return new Terrain(stand,s.slabs,air.keySet(),s.body);
    }

    /** Same observed stance graph and A* tie-break as acquisition. Only the destination is supplied. */
    public static Optional<Routes.Design> travel(AgentView view,Scene s,Cell goal,boolean alternatives) {
        if(!s.body.centered() || !s.floor.contains(s.start) || s.hand!=null ||
                s.start.y()!=goal.y() || s.start.equals(goal) || s.slabs.contains(s.start)) return Optional.empty();
        var terrain=terrain(view,s);
        var budget=new Budget(512);
        var path=route(s.start,goal,terrain,budget,Approach.EXACT);
        if(path==null || path.size()>6 || !flat(s,path)) return Optional.empty();
        List<Cell> other=alternatives?alternative(s,path,terrain,budget):List.of();
        return Optional.of(Routes.design(s.start,path,other,s.body));
    }

    // Only the dependencies of the already selected polylines. No additional search.
    public static boolean stillClear(AgentView view,Scene s,Routes.Design design) {
        if(!s.start.equals(design.question().start()) || !s.body.equals(design.body()) ||
                !s.floor.contains(s.start) || s.hand!=null || s.slabs.contains(s.start)) return false;
        var graph=terrain(view,s);
        for(var path:List.of(design.a().path(),design.comparable()?design.b().path():List.<Cell>of())) {
            Cell from=s.start;
            for(var next:path) {
                if(!clear(from,next,graph)) return false;
                from=next;
            }
        }
        return true;
    }
    private static boolean flat(Scene s,List<Cell> path) {
        return path.stream().allMatch(c->c.y()==s.start.y() && !s.slabs.contains(c));
    }
    private static boolean clear(Cell a,Cell b,Terrain terrain) {
        if(a.equals(b) || a.y()!=b.y() || terrain.slabs.contains(b) || !terrain.stand.contains(b)) return false;
        return distance(a,b)==1 || Motor.clear(a,b,terrain.stand,terrain.slabs,terrain.body);
    }

    private static List<Cell> alternative(Scene s,List<Cell> path,Terrain terrain,Budget budget) {
        Cell target=path.get(path.size()-1);
        List<Cell> best=List.of();
        int bestTicks=Integer.MAX_VALUE,checked=0;
        double shortest=Double.MAX_VALUE;
        for(var pivot:terrain.stand) {
            if(pivot.y()!=s.start.y() || distance(pivot,s.start)>8) continue;
            if(++checked>81 || !budget.spend(true)) break;
            if(!clear(s.start,pivot,terrain) || !clear(pivot,target,terrain)) continue;
            var trial=List.of(pivot,target);
            if(trial.equals(path)) continue;
            // Splitting one straight line into more actions is not another route.
            if(path.size()==1 && (pivot.x()-s.start.x())*(target.z()-s.start.z())==
                    (pivot.z()-s.start.z())*(target.x()-s.start.x())) continue;
            var estimate=Routes.predict(s.start,trial);
            if(estimate.ticks()<bestTicks || estimate.ticks()==bestTicks && (estimate.length()<shortest ||
                    estimate.length()==shortest && distance(s.start,pivot)<distance(s.start,best.get(0)))) {
                bestTicks=estimate.ticks();
                shortest=estimate.length();
                best=trial;
            }
        }
        return best;
    }

    public record Computation(Plan plan,long routeNs,Acquisition.Choice choice,long reasoningNs) {}
    public static Computation measure(AgentView view,Input input) {
        return measure(view,input,null);
    }
    public static boolean preferAlternative(Routes.Design design,RouteEvidence.Book book,long now) {
        if(!design.comparable()) return false;
        var claim=book.claim(Routes.dependency(design),now);
        return claim.status()==RouteEvidence.Status.SUPPORTED && claim.meanA()-claim.meanB()>=Routes.MIN_GAIN;
    }
    public static Computation measure(AgentView view,Input input,RouteEvidence.Book book) {
        return measure(view,input,book,null);
    }
    public static Computation measure(AgentView view,Input input,RouteEvidence.Book book,Acquisition.Policy policy) {
        var budget=new Budget(input.budget);
        var plan=solve(view,input,budget,book,policy);
        return new Computation(plan,budget.routeNs,budget.choice,budget.reasoningNs);
    }
    public static Plan solve(AgentView view,Input input) {
        return measure(view,input).plan;
    }
    private static Plan solve(AgentView view,Input input,Budget budget,RouteEvidence.Book book,Acquisition.Policy policy) {
        var s=input.scene;
        var desired=input.goal.desired();
        long deficit=Math.max(0,desired.minimum().value()-s.stock);
        if(deficit==0) return new Plan(Status.FOUND,List.of(),null,0,0,0,0,0);
        if(deficit>s.capacity) return new Plan(Status.INFEASIBLE_UNDER_MODEL,List.of(),null,deficit,0,0,0,0);
        var terrain=terrain(view,s);
        var stand=terrain.stand;
        var actions=EnumSet.noneOf(Definition.class);
        relevant(Predicate.STOCK,actions);
        Branch best=null;
        var bids=new LinkedHashMap<Source,Branch>();
        Source selected=null,priorSource=null;
        // Compare both ends of the transferable price interval on the same bindings.
        Source fast=null,slow=null;
        int fastCost=Integer.MAX_VALUE,slowCost=Integer.MAX_VALUE;
        int priorCost=Integer.MAX_VALUE,selectedWalk=MOVE_TO.ticks;
        int remaining=s.sources.size();
        var ordered=remaining<8?s.sources:s.sources.stream().sorted(
                Comparator.comparingInt((Source x)->distance(x.cell,s.start))
                    .thenComparing(Source::cell,Avs.ORDER).thenComparing(x->x.form.key())).toList();
        for(var source:ordered) {
            // Reserve an equal share for later bindings. Unused work rolls forward.
            budget.reserve=Math.max(0,budget.left-Math.max(4,budget.left/remaining--));

            if(input.avoid.contains(source)) continue;
            var rule=input.rules.get(source.form);
            if(!(rule==null?source.form:rule.output()).equals(desired.item())) continue;
            var path=route(s.start,source.cell,terrain,budget,rule!=null?Approach.MINE:
                    stand.contains(source.cell)?Approach.EXACT:
                    source.equals(input.reposition)?Approach.REPOSITION:Approach.CONTACT);
            if(path==null) continue;
            // A whole flat route, no tool switch. All solutions for this binding
            // traverse exactly this path, so the prior ranking needs no second search.
            boolean ordinary=!path.isEmpty() && s.hand==null && (rule==null || rule.tool()==null) && !s.slabs.contains(s.start);
            for(int i=0;i<path.size() && ordinary;i++) {
                var c=path.get(i);
                ordinary=c.y()==s.start.y() && !s.slabs.contains(c) && Motor.leg(s.start,path,i,s.slabs).ordinary();
            }
            int walk=ordinary && (input.walk.basis()==Experience.Basis.SUPPORTED ||
                    input.walk.basis()==Experience.Basis.OBSERVED ||
                    input.walk.basis()==Experience.Basis.REPORTED)?input.walk.ticks():MOVE_TO.ticks;
            var candidate=new Binding(source,path,rule,desired.item(),s,walk).search(actions,budget);
            if(candidate==null) continue;
            budget.alternatives++;
            if(policy!=null && s.hand==null && s.slabs.isEmpty() && source.cell.y()==s.start.y()
                    && (rule==null || rule.tool()==null) && flat(s,path)) bids.put(source,candidate);
            int original=candidate.cost+path.size()*(MOVE_TO.ticks-walk);
            int units=ordinary?path.size():0;
            int low=original+units*(Communication.MIN-MOVE_TO.ticks);
            int high=original+units*(Communication.MAX-MOVE_TO.ticks);
            if(low<fastCost) { fast=source; fastCost=low; }
            if(high<slowCost) { slow=source; slowCost=high; }
            if(original<priorCost) { priorCost=original; priorSource=source; }
            if(best==null || best.cost>candidate.cost) { best=candidate; selected=source; selectedWalk=walk; }
        }
        if(policy!=null && best!=null && !budget.truncated) {
            var required=policy.required();
            if(required!=null && bids.containsKey(required)) {
                best=bids.get(required);
                selected=required;
            } else if(required==null && bids.size()==2 && s.sources.size()==2) {
                var block=bids.keySet().stream().filter(x->x.form.kind()==Kind.BLOCK).findFirst().orElse(null);
                var item=bids.keySet().stream().filter(x->x.form.kind()==Kind.ITEM).findFirst().orElse(null);
                if(block!=null && item!=null && !block.cell.equals(item.cell)) {
                    var rule=input.rules.get(block.form);
                    var context=new Acquisition.Context(desired.item(),block.form,rule.ticks());
                    var offer=new Acquisition.Offer(block,item,context,
                            bids.get(block).cost-rule.ticks()-LOOK_AT.ticks-PICKUP_ITEM.ticks,
                            bids.get(item).cost-PICKUP_ITEM.ticks);
                    long begin=System.nanoTime();
                    var choice=budget.choice=Acquisition.choose(offer,policy,deficit);
                    budget.reasoningNs+=System.nanoTime()-begin;
                    if(choice.train()) {
                        selected=choice.firstMine()?block:item;
                        best=bids.get(selected);
                    } else if(choice.price()!=null) {
                        var price=choice.price();
                        int x=price.cost(true,offer),y=price.cost(false,offer);
                        if(Math.abs(x-y)>=Acquisition.MARGIN) {
                            selected=x<y?block:item;
                            best=bids.get(selected);
                            best=new Branch(best.world,best.steps,Math.min(x,y));
                        }
                    }
                }
            }
            if(bids.containsKey(selected)) {
                var walks=best.steps.stream().filter(s1->s1.action()==MOVE_TO).toList();
                selectedWalk=walks.isEmpty() || walks.stream().anyMatch(s1->!s1.leg().ordinary())?
                        MOVE_TO.ticks:input.walk.ticks();
            }
        }
        if(best!=null) {
            var prefix=new ArrayList<Step>();
            for(var step:best.steps) {
                prefix.add(step);
                if(step.action()==BREAK_BLOCK) break; // conditional loose item requires new evidence
            }
            // Refine the locomotion prefix only after stock/source selection. No extra
            // search at the expense of a stock binding, no change to EL or CL prices.
            if(book!=null && !book.pairs().isEmpty() && budget.left>=81 && s.body.centered()
                    && s.hand==null && !s.slabs.contains(s.start) && selectedWalk==MOVE_TO.ticks) {
                var original=prefix.stream().takeWhile(step->step.action()==MOVE_TO).map(Step::target).toList();
                if(original.size()==2 && flat(s,original)) {
                    var other=alternative(s,original,terrain,budget);
                    var design=Routes.design(s.start,original,other,s.body);
                    if(preferAlternative(design,book,view.observedAt().value())) {
                        for(int i=0;i<2;i++) prefix.set(i,new Step(MOVE_TO,other.get(i),null,false,
                                Motor.leg(s.start,other,i,s.slabs)));
                        // Replace the entire prefix. Awakening shares adjacent acknowledgements.
                        int measured=book.claim(Routes.dependency(design),view.observedAt().value()).meanB();
                        int rest=best.cost-(design.a().ticks()-original.size()+1);
                        best=new Branch(best.world,best.steps,rest+measured-other.size()+1);
                    }
                }
            }
            return new Plan(!budget.truncated && deficit==1 && prefix.size()==best.steps.size()?Status.FOUND:Status.PARTIAL,
                    prefix,selected,deficit,best.cost,budget.expanded,budget.paths,budget.alternatives,
                    selectedWalk,!selected.equals(priorSource),!Objects.equals(fast,slow));
        }
        budget.reserve=0;
        var frontier=stand.stream()
                .sorted(Comparator.comparingInt((Cell c)->distance(c,s.start)).thenComparing(Avs.ORDER))
                .flatMap(c->java.util.stream.IntStream.of(0,2,3,5).mapToObj(i->new Frontier(c,Avs.next(c,i))))
                .filter(f->distance(f.face,s.center)<=s.radius && !input.visited.contains(f.face)
                        && view.occupied(f.face)==Truth.UNKNOWN).limit(8).toList();
        for(var gap:frontier) {
            var path=route(s.start,gap.stand,terrain,budget,Approach.EXACT);
            if(path==null) continue;
            var steps=new ArrayList<Step>();
            int cost=3;
            for(int i=0;i<path.size();i++) {
                var p=path.get(i);
                var leg=Motor.leg(s.start,path,i,s.slabs);
                steps.add(new Step(MOVE_TO,p,null,s.slabs.contains(p),leg));
                cost+=leg.baseline()-(i==0?0:1);
            }
            var face=gap.face;
            steps.add(new Step(LOOK_AT,face,null));
            steps.add(new Step(OBSERVE,face,null));
            return new Plan(Status.NEEDS_INFORMATION,steps,null,deficit,cost,budget.expanded,budget.paths,0);
        }
        return new Plan(budget.left==0?Status.NO_PLAN_WITHIN_BUDGET:Status.NEEDS_INFORMATION,
                List.of(),null,deficit,0,budget.expanded,budget.paths,0);
    }
}
