package com.pocketharness.live;

import java.io.InterruptedIOException;

/** One reviewed lookup: exact query, schema pin, current consent, one dispatch. */
final class LookupApproval {
    interface Dispatch {
        String lookup(String pin,String query)throws Exception;
        void cancel();
    }
    static final class Evidence {
        final String tool,text;
        final boolean untrusted=true;
        Evidence(String tool,String text){this.tool=tool;this.text=text;}
    }
    enum State { PREVIEW,APPROVED,SENT,DONE,CANCELLED }

    private final String name,pin,query,preview;
    private final McpLookup.Guard guard;
    private final Dispatch dispatch;
    private State state=State.PREVIEW;

    private LookupApproval(String endpoint,String name,String pin,String query,
                           McpLookup.Guard guard,Dispatch dispatch){
        this.name=name;this.pin=pin;this.query=query;
        this.guard=guard;this.dispatch=dispatch;
        this.preview=endpoint+"\n"+name+"\n{\"query\":"+VisualJson.quote(query)+"}";
    }

    static LookupApproval preview(String endpoint,String name,String pin,String query,
                                  McpLookup.Guard guard,Dispatch dispatch){
        if(!text(endpoint) || !text(name) || !text(pin) || !validQuery(query) || guard==null || dispatch==null)
            throw new IllegalArgumentException("lookup");
        return new LookupApproval(endpoint,name,pin,query,guard,dispatch);
    }

    static Dispatch dispatch(final McpLookup client){
        if(client==null)throw new IllegalArgumentException("client");
        return new Dispatch(){
            public String lookup(String pin,String query)throws Exception{return client.lookup(pin,query);}
            public void cancel(){client.cancel();}
        };
    }

    static boolean validQuery(String value){
        return text(value) && value.length()<=512 && !value.contains("@") && !value.contains("://");
    }

    String preview(){return preview;}
    synchronized State state(){return state;}

    synchronized boolean approve(){
        if(state!=State.PREVIEW || !guard.current())return false;
        state=State.APPROVED;
        return true;
    }

    synchronized void cancel(){
        State prior=state;
        if(prior==State.DONE || prior==State.CANCELLED)return;
        state=State.CANCELLED;
        if(prior==State.SENT)dispatch.cancel();
    }

    Evidence send()throws Exception{
        synchronized(this){
            if(state!=State.APPROVED)throw new InterruptedIOException();
            if(!guard.current()){
                state=State.CANCELLED;
                throw new InterruptedIOException();
            }
            state=State.SENT;
        }
        String text;
        try{text=dispatch.lookup(pin,query);}
        catch(Exception failure){abort();throw failure;}
        synchronized(this){
            if(state==State.CANCELLED)throw new InterruptedIOException();
            if(!guard.current() || !validResult(text)){
                state=State.CANCELLED;
            }else{
                state=State.DONE;
                return new Evidence(name,text);
            }
        }
        dispatch.cancel();
        throw new InterruptedIOException();
    }

    private synchronized void abort(){
        if(state==State.DONE || state==State.CANCELLED)return;
        state=State.CANCELLED;
        dispatch.cancel();
    }

    private static boolean text(String value){
        return value!=null && !value.trim().isEmpty() && value.length()<=4096
            && !value.matches("(?s).*[\\p{C}\\p{Zl}\\p{Zp}].*");
    }
    private static boolean validResult(String text){
        if(text==null || text.trim().isEmpty() || text.length()>2000)return false;
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(c=='\n' || c=='\r' || c=='\t')continue;
            int type=Character.getType(c);
            if(type==Character.CONTROL || type==Character.FORMAT)return false;
        }
        return true;
    }
}
