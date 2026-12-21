package com.pocketharness.live;
import java.util.*;
public class RowScanTest {
    public static void main(String[] args){
        RowScan scan=RowScan.parse("List the unread updates from this morning.");
        String a="Unread Today 9:00 AM Travel", b="Unread Today 9:01 AM Travel",c="Unread Today 10:00 AM News";
        assert scan.collect(Arrays.asList("Read Today 8:30 AM Other",a,b),true);
        assert scan.collect(Arrays.asList(b,c,"Unread Today 1:00 PM Other"),true);
        assert !scan.collect(Arrays.asList(b,c,"Unread Today 1:00 PM Other"),true);
        assert new ArrayList<>(scan.results.keySet()).equals(Arrays.asList(a,b,c));
        assert scan.report(false).startsWith("Partial");
        RowScan end=RowScan.parse("Show unread items today");
        assert !end.collect(Arrays.asList(a,a,"Unread Yesterday News"),false);
        assert end.results.size()==1 && !end.report(false).startsWith("Partial");
        assert end.report(true).startsWith("Partial");
        assert RowScan.parse("Show unread items today and open one")==null;
    }
}
