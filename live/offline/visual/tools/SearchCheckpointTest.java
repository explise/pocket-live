package com.pocketharness.live;

import java.util.*;

public final class SearchCheckpointTest {
    public static void main(String[] args){
        for(String key:new String[]{"forecast","news","sports","music","movies","books","restaurants","cafes","parks","museums"}){
            Map<String,String> row=SearchCheckpoint.save("find the "+key,"app","go/1",1);
            assert key.equals(SearchCheckpoint.restore(row,"app","go/1",2));
            assert SearchCheckpoint.restore(row,"other","go/1",2).isEmpty();
            assert SearchCheckpoint.restore(row,"app","go/2",2).isEmpty();
            assert SearchCheckpoint.restore(row,"app","go/1",SearchCheckpoint.TTL+1).isEmpty();
            assert SearchCheckpoint.restore(row,"app","go/1",0).isEmpty();
            row.put("category","send mail");
            assert SearchCheckpoint.restore(row,"app","go/1",2).isEmpty();
        }
        for(String bad:new String[]{"my password","bank","private message","save the draft","coffee for Alex","weather then send"})
            assert SearchCheckpoint.category(bad).isEmpty();
    }
}
