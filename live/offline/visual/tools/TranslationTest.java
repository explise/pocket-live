package com.pocketharness.live;

public class TranslationTest {
    public static void main(String[] args)throws Exception{
        String json="{\"language\":\"Spanish\",\"english\":\"Today?\",\"replies\":[{\"meaning\":\"Yes\",\"draft\":\"Sí\"}]}";
        Translation pair=new Translation(json);
        assert pair.language.equals("Spanish");
        assert pair.english.equals("Today?") && pair.drafts.get(0).equals("Sí");
        assert Translation.requested("Translate this message");
        assert Translation.requested("Translate the selected text into English.");
        assert !Translation.requested("Don't translate this");
        assert !Translation.requested("Translate this and send it");
        for(String bad:new String[]{"", "OTP 12 34 56", "www.example.com", "test@example.org", "password"})
            assert Translation.privateText(bad);
        for(String bad:new String[]{json.replace("Sí","123456"),json.replace("draft","send"),
                json.replace("\"english\":","\"allow\":true,\"english\":"),
                json.replace("\"meaning\":","\"meaning\":\"duplicate\",\"meaning\":"),
                json.replace("Spanish","Español<script>"),json+" extra"}){
            try{new Translation(bad);throw new AssertionError("Accepted invalid translation");}
            catch(IllegalArgumentException|VisualJson.Error expected){}
        }
        System.out.println("Selection routing, translation schema and private data checks passed");
    }
}
