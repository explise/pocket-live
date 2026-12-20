package com.pocketharness.live;
public class BarTest {
    public static void main(String[] args){
        BarClearance s=new BarClearance(332,415,162,2091,1460,32);
        assert s.lift()==0;
        s.reserve(820,1900,1000,2350);
        assert s.lift()==0;
        s.reserve(432,2127,648,2337);
        assert s.lift()==158;
        s.reserve(414,1833,666,2085);
        assert s.lift()==452;
        s.reserve(210,1400,820,1820);
        assert s.lift()==0;
        System.out.println("Overlay clearance, adjacent controls and dense fallback passed");
    }
}
