package com.pocketharness.live;

import java.util.*;

/** Two stable observations are required before announcing an app as ready. */
final class LaunchState {
    enum Result { CHECKING, READY, SETUP, PERMISSION, UNVERIFIED, CANCELLED }
    private final String pkg, origin;
    private String prior="";
    private boolean seen;
    LaunchState(String pkg,String origin){this.pkg=pkg;this.origin=origin;}

    Result observe(String window,Collection<String> lines,boolean protectedPrompt,boolean active,boolean expired){
        if(!active)return Result.CANCELLED;
        if(protectedPrompt || LiveRules.systemPrompt(window))return Result.PERMISSION;
        if(!window.startsWith(pkg+" / ")){
            prior="";
            if(expired || seen || (!window.isEmpty() && !window.equals(origin)))return Result.UNVERIFIED;
            return Result.CHECKING;
        }
        seen=true;
        boolean visible=false;
        for(String raw:lines){
            String s=raw.toLowerCase(Locale.ROOT).trim();
            if(s.matches("sign in|log in|sign in to continue|set up( your)? account|finish setup|get started|choose an account|add an account|welcome to .+"))
                return Result.SETUP;
            if(s.matches("grant permission(s)?|permission(s)? required|allow access"))return Result.PERMISSION;
            if(!s.isEmpty())visible=true;
        }
        if(visible && prior.equals(window))return Result.READY;
        prior=visible?window:"";
        return expired?Result.UNVERIFIED:Result.CHECKING;
    }

    // Prefer actual app names such as "My Files" over a possessive prefix.
    static int match(String label,String request){
        String name=label.trim().replace(" ","");
        if(name.isEmpty())return 0;
        if(name.equalsIgnoreCase(request.replace(" ","")))return 2;
        if(request.startsWith("my ") && name.equalsIgnoreCase(request.substring(3).replace(" ","")))return 1;
        return 0;
    }
    static String message(Result state,String app){
        switch(state){
            case SETUP:return app+" needs setup.";
            case PERMISSION:return app+" needs your permission.";
            case READY:return app+" is ready.";
            case UNVERIFIED:return "Couldn’t verify that "+app+" opened.";
            default:return "";
        }
    }
}
