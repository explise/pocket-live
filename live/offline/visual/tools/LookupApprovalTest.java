package com.pocketharness.live;

public final class LookupApprovalTest {
    public static void main(String[] args)throws Exception{
        final boolean[] allowed={true};
        final int[] calls={0},cancels={0};
        final String[] seen=new String[2];
        LookupApproval.Dispatch dispatch=new LookupApproval.Dispatch(){
            public String lookup(String pin,String query){calls[0]++;seen[0]=pin;seen[1]=query;return "Synthetic public result";}
            public void cancel(){cancels[0]++;}
        };
        LookupApproval approval=LookupApproval.preview(
            "https://example.invalid/mcp","pinned_tool","pin-v1","synthetic query",
            ()->allowed[0],dispatch);
        check(approval.preview().contains("\"synthetic query\""));
        check(approval.approve());
        check(!approval.approve());
        LookupApproval.Evidence evidence=approval.send();
        check(calls[0]==1 && "pin-v1".equals(seen[0]) && "synthetic query".equals(seen[1]));
        check(evidence.untrusted && "Synthetic public result".equals(evidence.text));
        check(!approval.approve());
        rejected(approval);
        check(calls[0]==1);

        LookupApproval blocked=LookupApproval.preview(
            "https://example.invalid/mcp","t","p","q",()->true,dispatch);
        check(blocked.approve());
        blocked.cancel();
        rejected(blocked);
        check(calls[0]==1);

        LookupApproval revoked=LookupApproval.preview(
            "https://example.invalid/mcp","t","p","q",()->false,dispatch);
        check(!revoked.approve());
        rejected(revoked);
        check(calls[0]==1);

        for(int i=0;i<25;i++){
            allowed[0]=true;
            LookupApproval stale=LookupApproval.preview("https://example.invalid","lookup","pin","query",()->allowed[0],dispatch);
            check(stale.approve());
            if(i%2==0)stale.cancel();
            else allowed[0]=false;
            rejected(stale);
            check(calls[0]==1);
        }
        for(String bad:new String[]{""," ","a@b","https://x","file://x","ftp://x","bad\u0000","line\nbreak"})
            check(!LookupApproval.validQuery(bad));
        for(String bad:new String[]{"tool\nfake","tool\u2028fake","tool\u202efake"," "}){
            try{LookupApproval.preview("https://example.invalid",bad,"pin","query",()->true,dispatch);
                throw new AssertionError("invalid preview");}
            catch(IllegalArgumentException expected){}
        }
    }
    private static void rejected(LookupApproval approval){
        boolean rejected=false;
        try{approval.send();}catch(Exception expected){rejected=true;}
        if(!rejected)throw new AssertionError("duplicate lookup sent");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError("lookup approval");}
}
