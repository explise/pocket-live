package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
import java.math.BigDecimal;

/** Only explicitly selected line items. No floating point or inferred quantities. */
final class RowTotal {
    private static final String MONEY="(USD|CAD|AUD|INR|GBP|EUR|[$£€₹])\\s*(\\d{1,9}(?:\\.\\d{1,2})?)(?![\\d.,])";
    private static final Pattern PRICE=Pattern.compile(MONEY);
    private static final Pattern QTY=Pattern.compile("(?i)\\b(?:qty|quantity)\\s*[:=]?\\s*([1-9]\\d{0,2})(?![\\d.,])");
    private static final Pattern OLD=Pattern.compile("(?i)\\b(?:old price|was|original price)\\s*:?\\s*"+MONEY);
    static boolean requested(String text){
        return text.matches("(?i)^(?:how much (?:are|is)|total|add up|what is the total (?:for|of)) (?:the |these |my )?(?:(?:two|three|four|five|\\d+) )?selected (?:items|rows|products)(?: together)?[?.]?$");
    }
    static String calculate(String request,List<String> rows){
        String currency=null;
        BigDecimal sum=BigDecimal.ZERO;
        List<String> parts=new ArrayList<>();
        String unclear="Check the selected prices, quantities and currency. I can’t total them reliably.";
        for(String raw:rows){
            String s=OLD.matcher(raw).replaceAll(" ").trim();
            if(s.matches("(?i)^(?:sub[ -]?total|order total|summary|total|cart total|tax|shipping|savings|discount|selected items|grand total)\\b.*"))continue;
            Matcher price=PRICE.matcher(s);
            if(!price.find() || s.matches(".*[-−]\\s*(?:USD|CAD|AUD|INR|GBP|EUR|[$£€₹]).*"))return unclear;
            String unit=price.group(1);
            if(currency!=null && !currency.equals(unit))return "Choose items in a single currency.";
            currency=unit;
            BigDecimal amount=new BigDecimal(price.group(2));
            if(price.find())return unclear;
            Matcher quantity=QTY.matcher(s);
            int n=quantity.find()?Integer.parseInt(quantity.group(1)):0;
            if(n>0 && quantity.find() || n==0 && s.matches("(?i).*\\b(qty|quantity)\\b.*"))return unclear;
            boolean line=s.matches("(?i).*\\b(line total|item total)\\b.*");
            boolean each=s.matches("(?i).*\\b(each|unit|unit price|per item)\\b.*");
            if(each && (line || n==0) || !each && !line && (n>0 || s.matches(".*(?:\\d\\s*[x×]|[x×]\\s*\\d).*")))return unclear;
            BigDecimal item=each?amount.multiply(BigDecimal.valueOf(n)):amount;
            sum=sum.add(item);
            String label=s.split("(?i)\\s*(?:•|\\||qty|quantity|unit|line total|item total|"+MONEY+")",2)[0].trim();
            if(label.isEmpty() || parts.size()==20)return unclear;
            parts.add(label+"  ·  "+(each?n+" × "+unit+amount.toPlainString()+" = ":"")+unit+item.setScale(2).toPlainString());
        }
        Matcher count=Pattern.compile("(?i)\\b(two|three|four|five|\\d+) selected").matcher(request);
        if(count.find() && ClockCommand.number(count.group(1).toLowerCase(Locale.US))!=parts.size())
            return "I see "+parts.size()+" selected line items. Check which ones to include.";
        if(parts.isEmpty())return "Select the line items to total first.";
        return currency+sum.setScale(2).toPlainString()+" total\n"+join(parts);
    }
    private static String join(List<String> parts){
        StringBuilder output=new StringBuilder();
        for(String part:parts){if(output.length()>0)output.append('\n');output.append(part);}
        return output.toString();
    }
}
