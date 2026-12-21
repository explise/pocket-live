package com.pocketharness.live;
public class RoutePairTest {
    public static void main(String[] args){
        RoutePair p=new RoutePair("Market","West","East","bus",1000000);
        String s="{\"origin\":\"Market\",\"observed\":990000,\"routes\":["
            +"{\"destination\":\"East\",\"mode\":\"bus\",\"departure\":1000000,\"minutes\":16},"
            +"{\"destination\":\"West\",\"mode\":\"bus\",\"departure\":1000000,\"minutes\":25}]}";
        assert p.result(s,1000000).summary(p).contains("East is 9 min faster");
        assert p.result(s.replace("25","16"),1000000).summary(p).contains("Same travel time");
        for(String bad:new String[]{s.replaceFirst("bus","walk"),s.replaceFirst("1000000","1000001"),
            s.replace("East","West"),s.replace("990000","100"),s.replace("16","null"),s.replace("25","-1")})
            assert p.result(bad,1000000)==null;
        assert p.result(s,1500000)==null;
        assert RoutePair.requested("Which of these two libraries is quicker to reach by bus?");
    }
}
