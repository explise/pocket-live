package com.pocketharness.live;

import static com.pocketharness.live.LookupRouter.Slot.*;

public final class LookupRouterTest {
    public static void main(String[] args){
        for(int i=0;i<10;i++){
            String q="secondary station "+i;
            LookupRouter a=LookupRouter.parse("Look up "+q+" with my primary service",true,true);
            LookupRouter b=LookupRouter.parse("Look up "+q+" using secondary service",true,true);
            assert a.slot==PRIMARY && b.slot==SECONDARY && a.query.equals(q) && b.query.equals(q);
            assert LookupRouter.parse("Look up "+q+" using my connected service",true,true).slot==ASK;
        }
        assert LookupRouter.parse("Manage service",true,false).slot==PRIMARY;
        assert LookupRouter.parse("Manage service",false,true).slot==SECONDARY;
        assert LookupRouter.parse("Look up x with my primary service",false,true).slot==PRIMARY;
        assert LookupRouter.parse("Look up x with my secondary service",true,false).slot==SECONDARY;
        assert LookupRouter.parse("Look up x with primary service using secondary service",true,true).slot==ASK;
        assert LookupRouter.parse("Look up x using unapproved service",true,true)==null;
    }
}
