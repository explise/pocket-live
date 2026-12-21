package com.pocketharness.live;
import java.util.*;
public class StatementAmountsTest {
    public static void main(String[] args){
        StatementAmounts.Scan scan=StatementAmounts.scan(Arrays.asList("Tax: $1.00\nSubtotal: USD 10.00","Balance due: $11.00","Balance due: $11.00"));
        assert scan.found.size()==3 && scan.conflicts.isEmpty();
        assert scan.found.get(0).pages.equals(Arrays.asList(2,3));
        assert scan.found.get(0).amount.equals("$11.00");
        assert StatementAmounts.scan(Arrays.asList("Balance due €20,00","Balance due €30,00")).conflicts.size()==2;
        assert StatementAmounts.scan(Arrays.asList("Balance due 7","Balance due $3.00 $4.00","Balance due:","$2.00")).found.isEmpty();
        List<String> many=new ArrayList<>(Collections.nCopies(10,""));many.add("Balance due $1.00");
        assert StatementAmounts.scan(many).found.isEmpty();
        assert StatementAmounts.request("What is the balance due on this statement?")==StatementAmounts.Kind.BALANCE_DUE;
    }
}
