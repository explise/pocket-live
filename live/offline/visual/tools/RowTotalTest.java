package com.pocketharness.live;
import java.util.*;
public class RowTotalTest {
    public static void main(String[] args){
        String ask="How much are the two selected items together?";
        assert RowTotal.requested(ask);
        assert RowTotal.calculate(ask,Arrays.asList("Paper • Qty 2 • Unit $1.25","Pen • Was $5.99 • Line total $2.30","Subtotal $16.80")).startsWith("$4.80 total");
        for(String bad:new String[]{"Pen Qty 2 $2.00","Pen • Unit $2.00","Pen • €2.00","Pen • --","Pen $1.25 $2.25","Pen $1.254","Pen Qty 0 Unit $1.25"})
            assert !RowTotal.calculate(ask,Arrays.asList("Paper • $1.00",bad)).contains(" total\n"):bad;
        assert RowTotal.calculate(ask,Arrays.asList("A $0.10","B $0.20")).startsWith("$0.30 total");
    }
}
