package edu.csc320.pos;

import java.nio.file.*;
import java.util.*;

/** Run from an empty temporary directory: automatic placement, saved positions and shapes. */
public final class FloorLayoutCheck {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static boolean clear(List<MaintenanceStore.Table> tables,Map<Integer,FloorLayout.Spot> spots){
        for(var a:tables)for(var b:tables)if(a.id()!=b.id()&&FloorLayout.overlaps(spots.get(a.id()),a.shape(),spots.get(b.id()),b.shape(),0))return false;
        return true;
    }
    public static void main(String[] args){
        if(Files.exists(Path.of("data/restaurant-pos.db")))throw new IllegalStateException("Use an empty temporary directory.");
        try(Database db=new Database()){
            db.initialize();var store=new MaintenanceStore(db);store.addFloor("Roof");
            store.addTables("Roof",9,4,"RECTANGLE",100);store.saveTable(0,"Roof","Bar",2,"ROUND");
            var roof=store.tables().stream().filter(t->t.floor().equals("Roof")).toList();
            var spots=FloorLayout.arrange(roof,Map.of());
            check(roof.size()==10&&clear(roof,spots),"Automatic placement does not overlap");
            check(spots.values().stream().allMatch(s->s.x()>=0&&s.x()+7<=FloorLayout.COLUMNS),"Inside the grid");
            var bar=roof.getLast();store.setPosition(bar.id(),30,20);
            var saved=store.tables().stream().filter(t->t.id()==bar.id()).findFirst().orElseThrow();
            check(saved.x()==30&&saved.y()==20&&saved.shape().equals("ROUND"),"Position and shape saved");
            store.saveTable(bar.id(),"Roof","Bar",3,"ROUND");
            check(store.tables().stream().filter(t->t.id()==bar.id()).findFirst().orElseThrow().x()==30,"Editing keeps the position");
            store.saveTable(bar.id(),"Terrace","Bar",3,"ROUND");
            check(store.tables().stream().filter(t->t.id()==bar.id()).findFirst().orElseThrow().x()==null,"Changing floor clears the position");
        }
        System.out.println("PASS: floor placement, saved positions and shapes");
    }
}
