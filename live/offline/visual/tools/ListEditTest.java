package com.pocketharness.live;
import java.util.*;
public class ListEditTest {
    public static void main(String[] args){
        String first="Jane will publish by 2027-04-04";
        Map<String,String> lines=ListEdit.commitments(Arrays.asList(first,"Lovely day","TODO: Sync","> TODO: Sync",first));
        assert lines.size()==2 && lines.get("Sync").equals("TODO: Sync");
        assert ListEdit.commitments(Arrays.asList("“Jane will do it”","TODO: \"Do it\"","Jane will not come","Sam will go?")).isEmpty();
        assert ListEdit.commitments(Collections.nCopies(6,first)).isEmpty();
        List<String> items=Arrays.asList(null,first,"Sync");
        assert ListEdit.apply(items,"change item one to Jane will publish by 2027-04-05",false)==1;
        assert items.get(1).endsWith("05") && items.get(2).equals("Sync");
        assert ListEdit.apply(items,"remove item two",false)==2;
        assert ListEdit.apply(items,"remove item two",false)<0;
        assert ListEdit.apply(items,"remove item three",false)<0;
    }
}
