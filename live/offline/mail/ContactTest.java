package com.pocketharness.live;
public final class ContactTest {
    public static void main(String[] args){
        ContactDraft d=ContactDraft.parse("Make a new contact for Jo West with work number 212-555-0123");
        assert d!=null && d.name.equals("Jo West") && d.label.equals("work") && d.phone.equals("212-555-0123");
        d=ContactDraft.parse("Draft contact: email: jo@example.com, name: Jo West");
        assert d!=null && d.email.equals("jo@example.com") && d.phone.isEmpty();
        d=ContactDraft.parse("Open the contact form and fill in the fields: home: 555-1234, last name: West, first name: Jo. Don't save.");
        assert d!=null && d.label.equals("home") && d.name.equals("Jo West");
        d=ContactDraft.parse("Go to the new contact screen and enter the following details: First Name: Jo, Last Name: West, Phone: 212-555-0123, Phone Label: Work. Do NOT hit save.");
        assert d!=null && d.name.equals("Jo West") && d.label.equals("work") && d.phone.equals("212-555-0123");
        d=ContactDraft.parse("Create  a contact：name：Jo West， phone：212‑555–0123");
        assert d!=null && d.phone.equals("212-555-0123");
        assert ContactDraft.structuredRequest("Create a contact: unsupported: 2125550123");
        assert !ContactDraft.structuredRequest("Open Contacts");
        assert ContactDraft.parse("New contact Ava Stone +1 (202) 555-0148")!=null;
        for(String bad:new String[]{"Do not create a contact for Jo 5551234","new contact Jo and Al 5551234","new contact Sam 5551234 then call","create contact: name: Jo, phone: 5551234, number: 5557890","contact Jo at 5551234","new contact: first name: Zoe, phone: 5551234, note: secret","draft contact: name: Jo, email: hi","new contact Jo 12"}){
            assert ContactDraft.parse(bad)==null:bad;
        }
        System.out.println("Contact draft tests passed");
    }
}
