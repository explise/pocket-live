package com.pocketharness.live;
public final class AssistantRequestTest {
    private static void check(String input,String kind,String recipient,String body,String query){
        AssistantRequest r=AssistantRequest.parse(input);
        assert r!=null:input;
        assert kind.equals(r.kind) && recipient.equals(r.recipient) && body.equals(r.body) && query.equals(r.query):
            input+" -> "+r.kind+" / "+r.recipient+" / "+r.body+" / "+r.query;
    }
    public static void main(String[] args){
        check("Search best phones under 20000","web","","","best phones under 20000");
        check("Open Google and search for headphones","web","","","headphones");
        check("Open Chrome then search pizza recipes","web","","","pizza recipes");
        check("Open Google Chrome and search for how do I make tea","web","","","how do I make tea");
        check("Search for noise cancelling headphones without wires","web","","","noise cancelling headphones without wires");
        check("Google solar panels","web","","","solar panels");
        check("Ask DeepSeek to search the web for train times","web","","","train times");
        check("search for coffee in Delhi","web","","","coffee in Delhi");
        check("Look up C++ & Android","web","","","C++ & Android");
        check("Text Alex saying I will be late","sms","Alex","I will be late","");
        check("Send a WhatsApp message to Jo saying see you soon","whatsapp","Jo","see you soon","");
        check("Send a message to Alex on WhatsApp saying meet at five","whatsapp","Alex","meet at five","");
        check("Send a Telegram message to Sam saying on my way","telegram","Sam","on my way","");
        check("Send a message to +1 212 555 0123 saying let's meet","sms","+1 212 555 0123","let's meet","");
        check("Draft a message and send it to Alex saying call me","sms","Alex","call me","");
        check("Ask DeepSeek to draft a polite message to Alex about the delay","sms","Alex","","draft a polite message about the delay");
        for(String bad:new String[]{"Don't text Alex saying yes","Do not search for solar panels","Search Gmail for receipts",
            "Search for wifi in Settings","Find my itinerary in Travel Board","Find this icon","Search for Alex in WhatsApp","Search YouTube for jazz","find coffee near me","Search for cats then send it",
            "message Alex and then delete it","Open Settings","Draft an email to Jo","Send a message to Alex; pay Joe"})
            assert AssistantRequest.parse(bad)==null:bad;
        System.out.println("Standalone search and message routing passed");
    }
}
