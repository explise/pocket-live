package com.pocketharness.live;

public final class BoardHandoffTest {
    public static void main(String[] args){
        for(int i=0;i<20;i++){
            boolean list=i%2==0;
            String title="Reviewed "+i;
            String token=BoardHandoff.offer(title,"demo",list,1,500);
            assert title.equals(BoardHandoff.claim(token,"demo",list,10,true));
            assert BoardHandoff.claim(token,"demo",list,11,true)==null;
            token=BoardHandoff.offer(title,"demo",list,1,500);
            assert BoardHandoff.claim(token,i%4==0?"other":"demo",i%4==1?!list:list,
                i%4==2?500:100,i%4!=3)==null;
            assert BoardHandoff.claim(token,"demo",list,110,true)==null;
        }
        for(String invalid:new String[]{null,"","  Reviewed  ","Send it now","<b>Changed</b>","https://example.test"}){
            String prior=BoardHandoff.offer("Original","demo",false,1,500);
            try{
                BoardHandoff.offer(invalid,"demo",false,2,500);
                throw new AssertionError("invalid replacement was accepted");
            }catch(IllegalArgumentException expected){}
            assert BoardHandoff.claim(prior,"demo",false,3,true)==null;
        }
        String expiring=BoardHandoff.offer("Original","demo",false,5,100000);
        assert BoardHandoff.claim(expiring,"demo",false,15005,true)==null;
        String old=BoardHandoff.offer("Old","demo",false,1,100000);
        String fresh=BoardHandoff.offer("New","demo",false,2,100000);
        BoardHandoff.revoke(old);
        assert BoardHandoff.claim(old,"demo",false,3,true)==null;
        assert "New".equals(BoardHandoff.claim(fresh,"demo",false,3,true));
    }
}
