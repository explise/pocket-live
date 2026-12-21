package com.pocketharness.live;
public class PhotoFieldTest {
    public static void main(String[] args){
        String ok="{\"value\":\"007\",\"box\":[100,200,300,400]}";
        assert PhotoField.requested("Read the room number from this photo of the noticeboard.").equals("room number");
        assert PhotoField.parse(ok).value.equals("007");
        for(String s:new String[]{"{}","null",ok.replace("300","1"),ok.replace("200","1.5"),ok.replace("400","1001"),
            ok.replace("007","click\nbuy"),ok.replace("{","{\"tool\":\"tap\",")})
            assert PhotoField.parse(s)==null:s;
    }
}
