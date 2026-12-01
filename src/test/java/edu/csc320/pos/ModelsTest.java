package edu.csc320.pos;

import org.junit.jupiter.api.Test;import java.util.List;import static org.junit.jupiter.api.Assertions.*;import static edu.csc320.pos.Models.*;

class ModelsTest {
    @Test void cartCalculatesOptionsAndQuantity(){Product p=new Product(1,1,"Burger",8,10,2,true);CartItem item=new CartItem(p,2,List.of(new AddOn(1,"Extras","Cheese",1.5,false)));assertEquals(9.5,item.unitPrice(),0.001);assertEquals(19,item.total(),0.001);}
    @Test void quantityCannotDropBelowOne(){Product p=new Product(1,1,"Tea",2,10,2,true);CartItem item=new CartItem(p,1,List.of());item.setQuantity(-3);assertEquals(1,item.quantity());}
}
