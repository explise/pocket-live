package com.pocketharness.live;

import java.util.*;

public class EditTest {
    public static void main(String[] args){
        Sketch orders=new Sketch();
        orders.labels.addAll(Arrays.asList("Online order","Phone order","Pickup","Counter"));
        assert SketchEdit.parse(orders,"renamed pick up to delivery").result.labels.get(2).equals("Delivery");
        assert SketchEdit.parse(orders,"do not rename pickup to delivery")==null;
        SketchEdit select=SketchEdit.parse(orders,"rename order to ticket");
        for(String unclear:new String[]{"the order","counter","it","rename phone order to something else"}){
            select.answer(unclear);assert select.choices.size()==2 && select.result==null;
        }
        select.answer("the phone one");
        assert select.result.labels.get(1).equals("Ticket");
        Sketch base=new Sketch();
        base.labels.addAll(Arrays.asList("Busy cafe","Lunch order","Kitchen ticket","Cashier takes payment","Kitchen prepares food","Customer picks up lunch","Buzzer alerts lunch"));
        for(int[] edge:new int[][]{{0,1},{1,2},{1,3},{2,4},{3,5},{4,5},{4,6},{6,5}})base.links[edge[0]][edge[1]]=true;
        for(String line:new String[]{"remove the arrow from food to customer","delete the connection from the kitchen to the customer","disconnect food from customer"}){
            Sketch g=SketchEdit.parse(base,line).result;
            assert g.edges()==7 && !g.links[4][5] && g.links[4][6] && g.links[6][5]:line;
        }
        assert base.edges()==8;
        SketchEdit fork=SketchEdit.parse(base,"remove the direct arrow from food to lunch");
        assert fork.choices.equals(Arrays.asList(5,6));
        fork.answer("five");assert fork.result==null && fork.choices.size()==2;
        fork.answer("number two");assert !fork.result.links[4][6] && fork.result.links[4][5];
        SketchEdit rename=SketchEdit.parse(base,"rename kitchen to grill");
        assert rename.choices.size()==2 && rename.result==null;
        rename.answer("the second one");assert rename.result.labels.get(4).equals("Grill") && rename.result.edges()==8;
        SketchEdit insert=SketchEdit.parse(base,"insert a receipt between the order and the cashier");
        assert insert.result.labels.get(7).equals("Receipt") && insert.result.links[1][7] && insert.result.links[7][3] && !insert.result.links[1][3];
        int[] levels=insert.result.levels(),cols=insert.result.columns(levels);
        assert levels[2]==levels[7] && levels[3]==levels[4];
        assert cols[2]==cols[4] && cols[7]==cols[3] && cols[2]!=cols[7]:"crossed lane";
        SketchEdit reverse=SketchEdit.parse(base,"reverse the arrow from the order to the ticket");
        assert reverse.result.links[2][1] && !reverse.result.links[1][2];
        for(String line:new String[]{"rename the order to busy cafe","remove the arrow from customer to food","remove the arrow from cafe to receipt","put food between cafe and customer"})
            assert SketchEdit.parse(base,line).result==null:line;
        for(String line:new String[]{"don't remove the arrow from food to customer","delete my notes","disconnect my phone","remove food","literal note rename the order to payment"})
            assert SketchEdit.parse(base,line)==null;
        assert base.edges()==8 && base.labels.size()==7;
        System.out.println("Scoped graph edits, direction, ambiguous choices and immutable undo passed");
    }
}
