package edu.csc320.pos;

import java.util.*;

/** Grid geometry shared by the floor plan editor and the Sales screen. */
public final class FloorLayout {
    public static final int CELL=24,COLUMNS=44;
    public static final List<String> SHAPES=List.of("SQUARE","RECTANGLE","ROUND");
    public record Spot(int x,int y) {}
    private FloorLayout() {}

    public static int width(String shape){return "RECTANGLE".equals(shape)?7:5;}
    public static int height(String shape){return 5;}
    public static boolean overlaps(Spot a,String shapeA,Spot b,String shapeB,int gap){
        return a.x()<b.x()+width(shapeB)+gap&&b.x()<a.x()+width(shapeA)+gap&&a.y()<b.y()+height(shapeB)+gap&&b.y()<a.y()+height(shapeA)+gap;
    }

    /** Unsaved moves win, then saved positions; tables without one take the first free space. */
    public static Map<Integer,Spot> arrange(List<MaintenanceStore.Table> tables,Map<Integer,Spot> moved){
        Map<Integer,Spot> placed=new LinkedHashMap<>();Map<Integer,String> shapes=new HashMap<>();
        tables.forEach(t->shapes.put(t.id(),t.shape()));
        for(var t:tables){
            Spot spot=moved.getOrDefault(t.id(),t.x()==null?null:new Spot(t.x(),t.y()));
            if(spot!=null)placed.put(t.id(),spot);
        }
        for(var t:tables)if(!placed.containsKey(t.id()))placed.put(t.id(),free(t.shape(),placed,shapes));
        return placed;
    }
    private static Spot free(String shape,Map<Integer,Spot> placed,Map<Integer,String> shapes){
        for(int y=1;;y++)for(int x=1;x+width(shape)<COLUMNS;x++){
            Spot spot=new Spot(x,y);
            if(placed.entrySet().stream().noneMatch(e->overlaps(spot,shape,e.getValue(),shapes.get(e.getKey()),1)))return spot;
        }
    }
}
