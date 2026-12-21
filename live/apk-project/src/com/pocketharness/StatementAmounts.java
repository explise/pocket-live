package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Strict, local parsing of explicitly labeled monetary amounts. */
final class StatementAmounts {
    static final int MAX_PAGES=10;
    enum Kind {
        BALANCE_DUE("Balance due"),SUBTOTAL("Subtotal"),TAX("Tax");
        final String label;
        Kind(String label){this.label=label;}
    }
    static final class Hit {
        final Kind kind;final String amount;final List<Integer> pages;
        Hit(Kind kind,String amount,List<Integer> pages){
            this.kind=kind;this.amount=amount;this.pages=Collections.unmodifiableList(pages);
        }
    }
    static final class Scan {
        final List<Hit> found,conflicts;final int pages;
        Scan(List<Hit> found,List<Hit> conflicts,int pages){
            this.found=Collections.unmodifiableList(found);
            this.conflicts=Collections.unmodifiableList(conflicts);this.pages=pages;
        }
    }
    private static final class Seen {
        final String amount;final LinkedHashSet<Integer> pages=new LinkedHashSet<>();
        Seen(String amount){this.amount=amount;}
    }
    private static final String CURRENCY=
        "(?:US\\$|CA\\$|AU\\$|NZ\\$|HK\\$|USD|EUR|GBP|CAD|AUD|NZD|SGD|HKD|CHF|JPY|INR|[$€£¥₹])";
    private static final String NUMBER=
        "[-−]?(?:\\d{1,3}(?:,\\d{3})+\\.\\d{2}|\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+[.,]\\d{2})";
    private static final String MONEY=CURRENCY+"[ \\u00a0]?"+NUMBER+"|"+NUMBER+"[ \\u00a0]?"+CURRENCY;
    private static final Pattern LABEL=Pattern.compile(
        "(?i)\\b(balance[ \\t]+due|amount[ \\t]+due|total[ \\t]+due|sub-?total|"+
        "sales[ \\t]+tax|tax|vat|gst|hst)\\b[ \\t]*(?:[:=\\-–—][ \\t]*)?("+MONEY+")"+
        "(?!\\d|[.,]\\d|[ \\u00a0]?"+CURRENCY+")");
    private static final Pattern TRAILING=Pattern.compile(MONEY);
    private static final Pattern LINE=Pattern.compile("\\r\\n|\\n|\\r");

    private StatementAmounts(){}
    static Kind request(String raw){
        String s=raw.toLowerCase(Locale.US);
        if(!s.matches(".*\\b(pdf|statement|invoice)\\b.*"))return null;
        if(s.matches(".*\\b(balance due|amount due|total due)\\b.*"))return Kind.BALANCE_DUE;
        if(s.contains("subtotal"))return Kind.SUBTOTAL;
        if(s.matches(".*\\b(tax|vat|gst)\\b.*"))return Kind.TAX;
        return null;
    }

    static Scan scan(List<String> pageText){
        EnumMap<Kind,LinkedHashMap<String,Seen>> seen=new EnumMap<>(Kind.class);
        int count=0;
        if(pageText!=null)for(String text:pageText){
            if(count==MAX_PAGES)break;
            count++;
            if(text==null)continue;
            for(String line:LINE.split(text)){
                List<int[]> spans=new ArrayList<>();
                List<String> amounts=new ArrayList<>();
                List<Kind> kinds=new ArrayList<>();
                Matcher m=LABEL.matcher(line);
                while(m.find()){
                    spans.add(new int[]{m.start(),m.end()});
                    amounts.add(m.group(2));kinds.add(kind(m.group(1)));
                }
                for(int i=0;i<spans.size();i++){
                    String rest=line.substring(spans.get(i)[1],
                        i+1<spans.size()?spans.get(i+1)[0]:line.length());
                    if(TRAILING.matcher(rest).find())continue;
                    String shown=amounts.get(i).replace('\u00a0',' ');
                    String key=shown.toUpperCase(Locale.ROOT);
                    LinkedHashMap<String,Seen> by=seen.get(kinds.get(i));
                    if(by==null){by=new LinkedHashMap<>();seen.put(kinds.get(i),by);}
                    Seen hit=by.get(key);
                    if(hit==null){hit=new Seen(shown);by.put(key,hit);}
                    hit.pages.add(count);
                }
            }
        }
        List<Hit> found=new ArrayList<>(),conflicts=new ArrayList<>();
        for(Kind kind:Kind.values()){
            LinkedHashMap<String,Seen> by=seen.get(kind);
            if(by==null)continue;
            boolean one=by.size()==1;
            for(Seen value:by.values()){
                Hit hit=new Hit(kind,value.amount,new ArrayList<>(value.pages));
                (one?found:conflicts).add(hit);
            }
        }
        return new Scan(found,conflicts,count);
    }
    private static Kind kind(String label){
        label=label.toLowerCase(Locale.ROOT);
        if(label.startsWith("sub"))return Kind.SUBTOTAL;
        return label.endsWith("due")?Kind.BALANCE_DUE:Kind.TAX;
    }
}
