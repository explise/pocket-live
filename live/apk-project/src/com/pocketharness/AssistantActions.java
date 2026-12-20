package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.*;
import android.net.Uri;

final class AssistantActions {
    private AssistantActions(){}
    static String handle(Context context,String raw,boolean spoken){
        AssistantRequest request=AssistantRequest.parse(raw);
        if(request==null)return null;
        if(context.getSystemService(KeyguardManager.class).isKeyguardLocked())return "Unlock your phone first.";
        if(request.kind.equals("web")){
            if(raw.matches("(?i)^search for .+ in .+")){
                ScreenGoal goal=ScreenGoal.parse(raw);
                if(goal!=null && goal.searchText!=null && Offline.resolve(context,goal)!=null)return null;
            }
            if(Hybrid.sensitive(request.query))return "Keep private codes out of web searches.";
            return PhoneActions.run(context,PhoneCommand.web(request.query));
        }
        if(Hybrid.sensitive(request.body) || Hybrid.sensitive(request.query))
            return "Keep private codes out of messages.";
        return review(context,request,spoken);
    }
    static String review(Context context,AssistantRequest r,boolean spoken){
        try{
            context.startActivity(new Intent(context,MessageActivity.class)
                .putExtra("channel",r.kind).putExtra("recipient",r.recipient)
                .putExtra("body",r.body).putExtra("instruction",r.query).putExtra("spoken",spoken)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return "Review your message. Nothing sent.";
        }catch(ActivityNotFoundException | SecurityException e){return "Couldn’t open the message editor.";}
    }
    static Intent compose(String kind,String recipient,String body){
        if(body.trim().isEmpty())throw new IllegalArgumentException();
        if("sms".equals(kind)){
            if(!recipient.isEmpty() && !AssistantRequest.number(recipient))throw new IllegalArgumentException();
            String phone=recipient.replaceAll("[^+0-9]","");
            return new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+Uri.encode(phone,"+")))
                .putExtra("sms_body",body);
        }
        String app;
        if("whatsapp".equals(kind))app="com.whatsapp";
        else if("telegram".equals(kind))app="org.telegram.messenger";
        else throw new IllegalArgumentException();
        // The destination app owns chat selection. A display name is not an address.
        return new Intent(Intent.ACTION_SEND).setPackage(app).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT,body);
    }
}
