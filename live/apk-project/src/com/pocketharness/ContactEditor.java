package com.pocketharness.live;

import android.content.*;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.Intents.Insert;

final class ContactEditor {
    static boolean open(Context context,ContactDraft draft){
        Intent editor=new Intent(Intent.ACTION_INSERT,ContactsContract.Contacts.CONTENT_URI)
            .putExtra(Insert.NAME,draft.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        if(!draft.phone.isEmpty()){
            int type=draft.label.equals("home")?Phone.TYPE_HOME:draft.label.equals("work")?Phone.TYPE_WORK:Phone.TYPE_MOBILE;
            editor.putExtra(Insert.PHONE,draft.phone).putExtra(Insert.PHONE_TYPE,type);
        }
        if(!draft.email.isEmpty())editor.putExtra(Insert.EMAIL,draft.email);
        try{context.startActivity(editor);return true;}
        catch(ActivityNotFoundException noUriHandler){
            // Some contact editors register only the MIME-based insert action.
            editor.setType(ContactsContract.RawContacts.CONTENT_TYPE);
            try{context.startActivity(editor);return true;}
            catch(ActivityNotFoundException|SecurityException unavailable){return false;}
        }catch(SecurityException denied){return false;}
    }
}
