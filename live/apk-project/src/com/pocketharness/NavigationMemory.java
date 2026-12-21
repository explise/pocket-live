package com.pocketharness.live;

import java.util.*;

/** A short-lived hint, never an executable replay. One per floating session. */
final class NavigationMemory {
    private String app="", provider="";
    private long revision, saved;
    private List<String> steps=Collections.emptyList();

    synchronized void remember(String pkg,String service,long consent,long now,List<String> route){
        if(pkg==null || pkg.isEmpty() || service==null || service.isEmpty())return;
        List<String> clean=new ArrayList<>();
        for(String tool:route){
            if("back".equals(tool)){
                if(!clean.isEmpty())clean.remove(clean.size()-1);
            }else if("tap".equals(tool) || "scroll".equals(tool) || "search".equals(tool) || "search_app".equals(tool)){
                clean.add(tool);
            }
        }
        if(clean.isEmpty() || clean.size()>8)return;
        app=pkg;provider=service;revision=consent;saved=now;
        steps=Collections.unmodifiableList(clean);
    }

    synchronized List<String> hint(String pkg,String service,long consent,long now){
        if(now<saved || now-saved>=RecentTurns.TTL || revision!=consent || !provider.equals(service))clear();
        return app.equals(pkg)?steps:Collections.emptyList();
    }

    synchronized void clear(){
        app=provider="";steps=Collections.emptyList();
    }
}
