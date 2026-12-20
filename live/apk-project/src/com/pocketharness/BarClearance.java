package com.pocketharness.live;

import java.util.ArrayList;

/** Geometry only. Pick the lowest unobstructed slot, or leave a crowded screen alone. */
final class BarClearance {
    private final int left,right,topLimit,base,height,gap;
    private final ArrayList<int[]> bands=new ArrayList<>();
    BarClearance(int x,int width,int height,int baseTop,int limit,int gap){
        this.left=x;right=x+width;this.height=height;base=baseTop;topLimit=limit;this.gap=gap;
    }
    boolean inRange(int x1,int y1,int x2,int y2){
        return x2+gap>left && x1-gap<right && y2+gap>topLimit && y1-gap<base+height;
    }
    void reserve(int x1,int y1,int x2,int y2){
        if(x1<x2 && y1<y2 && inRange(x1,y1,x2,y2))
            bands.add(new int[]{y1-gap,y2+gap});
    }
    int lift(){
        int y=base;
        for(int i=0;i<=bands.size() && y>=topLimit;i++){
            int next=y;
            for(int[] b:bands)if(y<b[1] && y+height>b[0])next=Math.min(next,b[0]-height);
            if(y==next)return base-y;
            y=next;
        }
        return 0;
    }
}
